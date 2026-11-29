/**
 * SANZAR Timed Recall & Spaced Review Engine
 * Adapted from hsk4unlock rules with >40% correction pass threshold:
 * - 10s initial reveal -> 5s after 1st mistake -> 3s after later mistakes
 * - Daily new-word cap of 25 (+5 extension batches)
 * - Daily + 3-day + 7-day cumulative review queues
 * - Bidirectional review testing (Word -> Meaning / Meaning -> Word)
 * - >40% missed-card correction pass until mastered
 */

export const REVEAL_INITIAL_SEC = 10;
export const REVEAL_FIRST_MISS_SEC = 5;
export const REVEAL_REPEAT_MISS_SEC = 3;
export const DAILY_NEW_CAP = 25;
export const DAILY_EXTENSION_BATCH = 5;
export const CORRECTION_MISS_THRESHOLD = 0.4;

export type RecallDirection = 'word_to_meaning' | 'meaning_to_word' | 'both';
export type RecallMode = 'lesson' | 'review';

export interface RecallCard {
  id: string;
  word: string;
  phonetic?: string;
  partOfSpeech?: string;
  meaning: string;
  lang: string;
}

export interface RecallReviewBatch {
  queue: string[];
  originalTotal: number;
  wrongIds: string[];
  correctionPass: boolean;
  reason: string;
}

export interface RecallPersistedState {
  firstStudyDay: string; // YYYY-MM-DD
  learnedDays: Record<string, string>; // cardId -> YYYY-MM-DD
  learnedTimestamps: Record<string, number>; // cardId -> epoch ms
  lastDailyReviewMs: number;
  lastThreeDayReviewDay: string;
  lastSevenDayReviewDay: string;
  dailyAllowanceDay: string;
  dailyAllowanceCount: number;
}

const STORAGE_KEY = 'sanzar.recall.state.v1';

export function todayIsoDate(now = new Date()): string {
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function parseIsoDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y || 2026, (m || 1) - 1, d || 1);
}

function daysBetween(earlierIso: string, laterIso: string): number {
  const msPerDay = 86_400_000;
  const a = parseIsoDate(earlierIso).getTime();
  const b = parseIsoDate(laterIso).getTime();
  return Math.floor((b - a) / msPerDay);
}

export function loadRecallState(): RecallPersistedState {
  const fallback: RecallPersistedState = {
    firstStudyDay: '',
    learnedDays: {},
    learnedTimestamps: {},
    lastDailyReviewMs: 0,
    lastThreeDayReviewDay: '',
    lastSevenDayReviewDay: '',
    dailyAllowanceDay: todayIsoDate(),
    dailyAllowanceCount: DAILY_NEW_CAP,
  };
  if (typeof window === 'undefined') return fallback;
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return fallback;
    const parsed = JSON.parse(raw) as Partial<RecallPersistedState>;
    return {
      ...fallback,
      ...parsed,
      learnedDays: parsed.learnedDays ?? {},
      learnedTimestamps: parsed.learnedTimestamps ?? {},
    };
  } catch {
    return fallback;
  }
}

export function saveRecallState(state: RecallPersistedState): void {
  if (typeof window === 'undefined') return;
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // ignore storage quota errors
  }
}

export function revealSecondsForMistakes(mistakes: number): number {
  if (mistakes <= 0) return REVEAL_INITIAL_SEC;
  if (mistakes === 1) return REVEAL_FIRST_MISS_SEC;
  return REVEAL_REPEAT_MISS_SEC;
}

function normalizeLatin(text: string): string {
  return text.trim().toLowerCase().replace(/\s+/g, ' ');
}

export function isWordAnswerCorrect(expectedWord: string, typed: string): boolean {
  const exp = expectedWord.trim();
  const got = typed.trim();
  if (!exp || !got) return false;
  // Exact match for CJK/Bangla scripts, case-insensitive whitespace-normalized for Latin
  if (/^[a-zA-Z0-9\s'-]+$/.test(exp)) {
    return normalizeLatin(exp) === normalizeLatin(got);
  }
  return exp === got;
}

export function isMeaningAnswerCorrect(expectedMeaning: string, typed: string): boolean {
  const got = normalizeLatin(typed);
  if (!got) return false;
  const full = normalizeLatin(expectedMeaning);
  if (got === full) return true;
  // Accept any distinct gloss separated by · , ; /
  const parts = expectedMeaning
    .split(/[·,;/|]/)
    .map((p) => normalizeLatin(p.replace(/\([^)]*\)/g, '')))
    .filter((p) => p.length >= 2);
  return parts.some((p) => p === got);
}

export function countNewLearnedToday(state: RecallPersistedState, today = todayIsoDate()): number {
  return Object.values(state.learnedDays).filter((d) => d === today).length;
}

export function getDailyAllowance(state: RecallPersistedState, today = todayIsoDate()): number {
  return state.dailyAllowanceDay === today ? state.dailyAllowanceCount : DAILY_NEW_CAP;
}

export function extendDailyAllowance(state: RecallPersistedState, today = todayIsoDate()): RecallPersistedState {
  const current = getDailyAllowance(state, today);
  return {
    ...state,
    dailyAllowanceDay: today,
    dailyAllowanceCount: current + DAILY_EXTENSION_BATCH,
  };
}

export function markCardLearned(
  state: RecallPersistedState,
  cardId: string,
  nowMs = Date.now(),
  today = todayIsoDate()
): RecallPersistedState {
  if (state.learnedTimestamps[cardId]) return state;
  return {
    ...state,
    firstStudyDay: state.firstStudyDay || today,
    learnedDays: { ...state.learnedDays, [cardId]: today },
    learnedTimestamps: { ...state.learnedTimestamps, [cardId]: nowMs },
  };
}

export function computeDueReview(
  state: RecallPersistedState,
  validCardIds: Set<string>,
  nowMs = Date.now(),
  today = todayIsoDate()
): { queue: string[]; reason: string; threeDayDue: boolean; sevenDayDue: boolean } {
  const learnedIds = Object.keys(state.learnedTimestamps).filter((id) => validCardIds.has(id));
  if (!learnedIds.length || !state.firstStudyDay) {
    return { queue: [], reason: '', threeDayDue: false, sevenDayDue: false };
  }

  const dailyIds = learnedIds.filter(
    (id) => state.learnedTimestamps[id] > state.lastDailyReviewMs && state.learnedTimestamps[id] <= nowMs
  );

  const last3 = state.lastThreeDayReviewDay || state.firstStudyDay;
  const last7 = state.lastSevenDayReviewDay || state.firstStudyDay;
  const threeDayDue = daysBetween(last3, today) >= 3;
  const sevenDayDue = daysBetween(last7, today) >= 7;

  const threeDayIds = threeDayDue
    ? learnedIds.filter((id) => {
        const d = state.learnedDays[id];
        if (!d) return false;
        const age = daysBetween(d, today);
        return age >= 1 && age <= 3;
      })
    : [];

  const sevenDayIds = sevenDayDue
    ? learnedIds.filter((id) => {
        const d = state.learnedDays[id];
        return !!d && daysBetween(d, today) >= 1;
      })
    : [];

  const labels: string[] = [];
  if (dailyIds.length) labels.push('Daily');
  if (threeDayDue && threeDayIds.length) labels.push('3-Day');
  if (sevenDayDue && sevenDayIds.length) labels.push('7-Day');

  const uniqueQueue = Array.from(new Set([...dailyIds, ...threeDayIds, ...sevenDayIds]));
  return {
    queue: uniqueQueue,
    reason: labels.join(' + '),
    threeDayDue,
    sevenDayDue,
  };
}

export function advanceReviewBatch(
  batch: RecallReviewBatch,
  missedCurrent: boolean
): {
  action: 'continue' | 'correction' | 'complete';
  batch: RecallReviewBatch;
  nextCardId: string | null;
} {
  const currentId = batch.queue[0];
  const nextWrong = missedCurrent && currentId
    ? Array.from(new Set([...batch.wrongIds, currentId]))
    : [...batch.wrongIds];
  const remaining = batch.queue.slice(1);

  if (remaining.length > 0) {
    const updated: RecallReviewBatch = { ...batch, queue: remaining, wrongIds: nextWrong };
    return { action: 'continue', batch: updated, nextCardId: remaining[0] };
  }

  // Batch ended: check >40% miss threshold (or any remaining misses during correction pass)
  if (!batch.correctionPass) {
    const total = Math.max(1, batch.originalTotal);
    const missRatio = nextWrong.length / total;
    if (missRatio > CORRECTION_MISS_THRESHOLD) {
      const correction: RecallReviewBatch = {
        ...batch,
        queue: nextWrong,
        originalTotal: nextWrong.length,
        wrongIds: [],
        correctionPass: true,
      };
      return { action: 'correction', batch: correction, nextCardId: nextWrong[0] };
    }
  } else if (nextWrong.length > 0) {
    const correction: RecallReviewBatch = {
      ...batch,
      queue: nextWrong,
      originalTotal: nextWrong.length,
      wrongIds: [],
      correctionPass: true,
    };
    return { action: 'correction', batch: correction, nextCardId: nextWrong[0] };
  }

  return {
    action: 'complete',
    batch: { ...batch, queue: [], wrongIds: nextWrong },
    nextCardId: null,
  };
}

export function markReviewComplete(
  state: RecallPersistedState,
  threeDayDue: boolean,
  sevenDayDue: boolean,
  nowMs = Date.now(),
  today = todayIsoDate()
): RecallPersistedState {
  return {
    ...state,
    lastDailyReviewMs: nowMs,
    lastThreeDayReviewDay: threeDayDue ? today : state.lastThreeDayReviewDay,
    lastSevenDayReviewDay: sevenDayDue ? today : state.lastSevenDayReviewDay,
  };
}

export function pickRandomReviewDirection(): RecallDirection {
  return Math.random() < 0.5 ? 'word_to_meaning' : 'meaning_to_word';
}

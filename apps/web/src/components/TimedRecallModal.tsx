import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  FastForward,
  Flame,
  Plus,
  RefreshCw,
  Sparkles,
  Volume2,
} from 'lucide-react';
import {
  DAILY_EXTENSION_BATCH,
  REVEAL_INITIAL_SEC,
  advanceReviewBatch,
  computeDueReview,
  countNewLearnedToday,
  extendDailyAllowance,
  getDailyAllowance,
  isMeaningAnswerCorrect,
  isWordAnswerCorrect,
  loadRecallState,
  markCardLearned,
  markReviewComplete,
  pickRandomReviewDirection,
  revealSecondsForMistakes,
  saveRecallState,
  type RecallCard,
  type RecallDirection,
  type RecallMode,
  type RecallPersistedState,
  type RecallReviewBatch,
} from '../lib/recall-engine';
import { Modal } from './SanzarUI';

interface TimedRecallModalProps {
  cards: RecallCard[];
  onClose: () => void;
  onSpeak?: (text: string, lang: string) => void;
}

type Phase = 'idle' | 'reveal' | 'answer' | 'cap_prompt' | 'done';

interface ParsedMeaning {
  primary: string;
  example?: string;
  translation?: string;
}

function parseMeaningSections(raw: string): ParsedMeaning {
  let text = raw.trim();
  let translation: string | undefined;
  let example: string | undefined;

  const transMatch = text.match(/\bTranslation:\s*([\s\S]+)$/i);
  if (transMatch) {
    translation = transMatch[1].trim();
    text = text.slice(0, transMatch.index).trim();
  }

  const exMatch = text.match(/\bExample:\s*([\s\S]+)$/i);
  if (exMatch) {
    example = exMatch[1].trim();
    text = text.slice(0, exMatch.index).trim();
  }

  return {
    primary: text || raw.trim(),
    example,
    translation,
  };
}

function isShortVocabWord(text: string): boolean {
  const trimmed = text.trim();
  return trimmed.length <= 18 && !trimmed.includes('?');
}

export const TimedRecallModal: React.FC<TimedRecallModalProps> = ({
  cards,
  onClose,
  onSpeak,
}) => {
  const [persisted, setPersisted] = useState<RecallPersistedState>(() => loadRecallState());
  const cardsById = useMemo(() => new Map(cards.map((c) => [c.id, c])), [cards]);
  const validIds = useMemo(() => new Set(cards.map((c) => c.id)), [cards]);

  const due = useMemo(() => computeDueReview(persisted, validIds), [persisted, validIds]);
  const unlearnedCards = useMemo(
    () => cards.filter((c) => !persisted.learnedTimestamps[c.id]),
    [cards, persisted.learnedTimestamps]
  );
  const learnedToday = countNewLearnedToday(persisted);
  const dailyAllowance = getDailyAllowance(persisted);

  const [mode, setMode] = useState<RecallMode>('lesson');
  const [phase, setPhase] = useState<Phase>('idle');
  const [currentCard, setCurrentCard] = useState<RecallCard | null>(null);
  const [direction, setDirection] = useState<RecallDirection>('both');
  const [revealTotalSec, setRevealTotalSec] = useState<number>(REVEAL_INITIAL_SEC);
  const [revealSecLeft, setRevealSecLeft] = useState<number>(REVEAL_INITIAL_SEC);
  const [mistakesOnCard, setMistakesOnCard] = useState<number>(0);
  const [wordInput, setWordInput] = useState('');
  const [meaningInput, setMeaningInput] = useState('');
  const [feedback, setFeedback] = useState<string | null>(null);
  const [batch, setBatch] = useState<RecallReviewBatch | null>(null);
  const [bannerNote, setBannerNote] = useState<string | null>(null);

  const updatePersisted = (next: RecallPersistedState) => {
    setPersisted(next);
    saveRecallState(next);
  };

  // Countdown during reveal phase (10s initial, 5s retry)
  useEffect(() => {
    if (phase !== 'reveal') return;
    if (revealSecLeft <= 0) {
      setPhase('answer');
      return;
    }
    const timer = window.setTimeout(() => {
      setRevealSecLeft((s) => Math.max(0, s - 1));
    }, 1000);
    return () => window.clearTimeout(timer);
  }, [phase, revealSecLeft]);

  const beginCard = (card: RecallCard, nextMode: RecallMode, nextDir: RecallDirection, mistakes = 0) => {
    const secs = revealSecondsForMistakes(mistakes);
    setMode(nextMode);
    setCurrentCard(card);
    setDirection(nextDir);
    setMistakesOnCard(mistakes);
    setWordInput('');
    setMeaningInput('');
    setFeedback(null);
    setRevealTotalSec(secs);
    setRevealSecLeft(secs);
    setPhase('reveal');
  };

  const startNextLesson = (stateOverride?: RecallPersistedState, skipId?: string) => {
    const st = stateOverride ?? persisted;
    const learnedCount = countNewLearnedToday(st);
    const allowance = getDailyAllowance(st);
    const pool = cards.filter((c) => !st.learnedTimestamps[c.id]);

    if (pool.length === 0) {
      setBannerNote('All saved cards have been mastered!');
      setPhase('done');
      return;
    }
    if (learnedCount >= allowance) {
      setPhase('cap_prompt');
      return;
    }

    let next = pool[0];
    if (skipId && pool.length > 1) {
      const idx = pool.findIndex((c) => c.id === skipId);
      next = pool[(idx + 1) % pool.length];
    }
    setBannerNote(null);
    beginCard(next, 'lesson', 'both', 0);
  };

  const startReviewSession = () => {
    const queue = due.queue.length > 0 ? due.queue : cards.map((c) => c.id);
    if (!queue.length) return;
    const first = cardsById.get(queue[0]);
    if (!first) return;
    const nextBatch: RecallReviewBatch = {
      queue,
      originalTotal: queue.length,
      wrongIds: [],
      correctionPass: false,
      reason: due.reason || 'Practice Review',
    };
    setBatch(nextBatch);
    setBannerNote(null);
    beginCard(first, 'review', pickRandomReviewDirection(), 0);
  };

  const handleNextOrSkip = () => {
    if (!currentCard) return;
    if (mode === 'lesson') {
      startNextLesson(persisted, currentCard.id);
    } else if (batch) {
      const step = advanceReviewBatch(batch, true);
      handleBatchStep(step);
    }
  };

  const handleBatchStep = (step: ReturnType<typeof advanceReviewBatch>) => {
    setBatch(step.batch);
    if (step.action === 'complete') {
      const updated = markReviewComplete(persisted, due.threeDayDue, due.sevenDayDue);
      updatePersisted(updated);
      setBannerNote('Review complete!');
      setPhase('done');
      return;
    }
    if (step.action === 'correction') {
      setBannerNote('Correction pass — repeat missed cards until mastered.');
    }
    const nextCard = step.nextCardId ? cardsById.get(step.nextCardId) : null;
    if (nextCard) {
      beginCard(nextCard, 'review', pickRandomReviewDirection(), 0);
    } else {
      setPhase('done');
    }
  };

  const handleSubmitAnswer = (e: React.FormEvent) => {
    e.preventDefault();
    if (!currentCard) return;

    const needWord = direction === 'both' || direction === 'meaning_to_word';
    const needMeaning = direction === 'both' || direction === 'word_to_meaning';

    const wordOk = !needWord || isWordAnswerCorrect(currentCard.word, wordInput);
    const meaningOk = !needMeaning || isMeaningAnswerCorrect(currentCard.meaning, meaningInput);

    if (!wordOk || !meaningOk) {
      const nextMistakes = mistakesOnCard + 1;
      const reReveal = revealSecondsForMistakes(nextMistakes);
      setMistakesOnCard(nextMistakes);
      setFeedback(`Not quite — review for ${reReveal}s`);
      setRevealTotalSec(reReveal);
      setRevealSecLeft(reReveal);
      setPhase('reveal');
      return;
    }

    if (mode === 'lesson') {
      const nextState = markCardLearned(persisted, currentCard.id);
      updatePersisted(nextState);
      startNextLesson(nextState);
    } else if (batch) {
      const step = advanceReviewBatch(batch, mistakesOnCard > 0);
      handleBatchStep(step);
    }
  };

  const handleExtendAllowance = () => {
    const next = extendDailyAllowance(persisted);
    updatePersisted(next);
    startNextLesson(next);
  };

  const parsedMeaning = useMemo(
    () => (currentCard ? parseMeaningSections(currentCard.meaning) : null),
    [currentCard]
  );

  const shortWord = currentCard ? isShortVocabWord(currentCard.word) : true;
  const progressPct = revealTotalSec > 0 ? Math.min(100, Math.max(0, (revealSecLeft / revealTotalSec) * 100)) : 0;

  return (
    <Modal title="Timed Recall" onClose={onClose}>
      <div className="space-y-4">
        {bannerNote && phase !== 'done' && (
          <div className="px-3 py-2 rounded-xl bg-amber-500/12 border border-amber-500/25 text-xs font-medium text-amber-800 dark:text-amber-200 flex items-center gap-2">
            <AlertTriangle className="w-3.5 h-3.5 shrink-0" />
            <span>{bannerNote}</span>
          </div>
        )}

        {/* IDLE LANDING */}
        {phase === 'idle' && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="sanzar-pill text-[11px] bg-sanzar-primarySoft text-sanzar-primary">
                  Today {learnedToday} / {dailyAllowance}
                </span>
                {due.queue.length > 0 && (
                  <span className="sanzar-pill text-[11px] bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/25">
                    {due.queue.length} due
                  </span>
                )}
              </div>
              <span className="text-[11px] text-sanzar-muted font-medium">10s · 5s retry</span>
            </div>

            <p className="text-xs text-sanzar-text2 leading-relaxed">
              Study each card for <strong>10s</strong>, then recall it from memory. Missed cards re-show for{' '}
              <strong>5s</strong>.
            </p>

            <div className="grid sm:grid-cols-2 gap-2.5">
              <button
                type="button"
                disabled={unlearnedCards.length === 0}
                onClick={() => startNextLesson()}
                className="p-4 rounded-2xl bg-sanzar-primary text-sanzar-onPrimary text-left space-y-1 hover:opacity-95 transition disabled:opacity-45"
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-sm">Learn New</span>
                  <Sparkles className="w-4 h-4 opacity-90" />
                </div>
                <p className="text-[11px] opacity-85">{unlearnedCards.length} remaining</p>
              </button>

              <button
                type="button"
                disabled={cards.length === 0}
                onClick={startReviewSession}
                className="p-4 rounded-2xl border border-sanzar-border bg-sanzar-surface2 text-left space-y-1 hover:border-sanzar-primary/50 transition disabled:opacity-45"
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-sm">
                    {due.queue.length > 0 ? `Due Review (${due.queue.length})` : `Practice (${cards.length})`}
                  </span>
                  <RefreshCw className="w-4 h-4 text-sanzar-primary" />
                </div>
                <p className="text-[11px] text-sanzar-muted">
                  {due.reason ? `${due.reason} review` : 'Bidirectional recall'}
                </p>
              </button>
            </div>
          </div>
        )}

        {/* REVEAL PHASE (10s / 5s) */}
        {phase === 'reveal' && currentCard && parsedMeaning && (
          <div className="space-y-3.5">
            <div className="space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="font-bold text-sanzar-primary inline-flex items-center gap-1.5 tabular-nums">
                  <Clock className="w-3.5 h-3.5" /> {revealSecLeft}s
                </span>
                <span className="text-sanzar-muted font-medium">
                  {mode === 'review' && batch
                    ? `${batch.correctionPass ? 'Correction · ' : ''}${batch.queue.length} left`
                    : `Today ${learnedToday} / ${dailyAllowance}`}
                </span>
              </div>
              <div className="h-1 w-full rounded-full bg-sanzar-border/70 overflow-hidden">
                <div
                  className="h-full rounded-full bg-sanzar-primary transition-all duration-1000 ease-linear"
                  style={{ width: `${progressPct}%` }}
                />
              </div>
            </div>

            {feedback && (
              <p className="text-xs font-medium text-sanzar-danger bg-sanzar-danger/10 border border-sanzar-danger/20 rounded-xl px-3 py-2">
                {feedback}
              </p>
            )}

            <div className="relative rounded-2xl bg-sanzar-surface2/80 border border-sanzar-border p-5 sm:p-6 space-y-4">
              {onSpeak && (
                <button
                  type="button"
                  onClick={() => onSpeak(currentCard.word, currentCard.lang)}
                  className="absolute top-3.5 right-3.5 p-2 rounded-xl text-sanzar-primary hover:bg-sanzar-primarySoft transition"
                  title="Pronounce"
                  aria-label="Pronounce"
                >
                  <Volume2 className="w-4 h-4" />
                </button>
              )}

              {/* Front / Prompt */}
              <div className={shortWord ? 'text-center space-y-1.5 pt-1' : 'text-left space-y-1.5 pr-9'}>
                <p
                  className={
                    shortWord
                      ? 'text-3xl font-bold tracking-tight text-sanzar-text'
                      : 'text-base sm:text-lg font-semibold leading-snug text-sanzar-text'
                  }
                >
                  {currentCard.word}
                </p>
                {(currentCard.phonetic || currentCard.partOfSpeech) && (
                  <div
                    className={`flex items-center gap-2 flex-wrap ${shortWord ? 'justify-center' : 'justify-start'}`}
                  >
                    {currentCard.phonetic && (
                      <span className="text-sm font-medium text-sanzar-primary">{currentCard.phonetic}</span>
                    )}
                    {currentCard.partOfSpeech && (
                      <span className="sanzar-pill text-[11px]">{currentCard.partOfSpeech}</span>
                    )}
                  </div>
                )}
              </div>

              {/* Back / Meaning */}
              <div
                className={`border-t border-sanzar-border/70 pt-3.5 space-y-2.5 ${
                  shortWord && !parsedMeaning.example && !parsedMeaning.translation ? 'text-center' : 'text-left'
                }`}
              >
                <p
                  className={
                    parsedMeaning.primary.length <= 48
                      ? 'text-base font-semibold text-sanzar-text leading-snug'
                      : 'text-sm text-sanzar-text leading-relaxed'
                  }
                >
                  {parsedMeaning.primary}
                </p>

                {(parsedMeaning.example || parsedMeaning.translation) && (
                  <div className="space-y-1.5 pt-1 text-xs text-sanzar-text2 leading-relaxed">
                    {parsedMeaning.example && (
                      <p>
                        <span className="font-semibold text-sanzar-muted mr-1.5">Example</span>
                        {parsedMeaning.example}
                      </p>
                    )}
                    {parsedMeaning.translation && (
                      <p className="text-sanzar-muted">{parsedMeaning.translation}</p>
                    )}
                  </div>
                )}
              </div>
            </div>

            <div className="flex items-center justify-between gap-2 pt-0.5">
              <button
                type="button"
                onClick={handleNextOrSkip}
                className="px-3.5 py-2 rounded-xl border border-sanzar-border text-xs font-semibold text-sanzar-text2 inline-flex items-center gap-1.5 hover:bg-sanzar-surface2 transition"
              >
                <FastForward className="w-3.5 h-3.5" /> Skip
              </button>
              <button
                type="button"
                onClick={() => setPhase('answer')}
                className="px-4 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold hover:opacity-95 transition"
              >
                I&apos;m Ready
              </button>
            </div>
          </div>
        )}

        {/* ANSWER PHASE (Hidden Source) */}
        {phase === 'answer' && currentCard && (
          <form onSubmit={handleSubmitAnswer} className="space-y-3.5">
            <div className="flex items-center justify-between text-xs text-sanzar-muted">
              <span className="font-semibold uppercase tracking-wider text-[11px]">
                {direction === 'both'
                  ? 'Recall word & meaning'
                  : direction === 'word_to_meaning'
                    ? 'Type the meaning'
                    : 'Type the word'}
              </span>
              <span className="font-medium">
                {mode === 'review' && batch
                  ? `${batch.queue.length} left`
                  : `Today ${learnedToday} / ${dailyAllowance}`}
              </span>
            </div>

            {direction !== 'both' && (
              <div className="p-4 rounded-2xl bg-sanzar-surface2/80 border border-sanzar-border">
                {direction === 'word_to_meaning' && (
                  <p
                    className={
                      shortWord
                        ? 'text-2xl font-bold text-center text-sanzar-text'
                        : 'text-base font-semibold leading-snug text-sanzar-text'
                    }
                  >
                    {currentCard.word}
                  </p>
                )}
                {direction === 'meaning_to_word' && (
                  <p className="text-sm sm:text-base font-medium leading-relaxed text-sanzar-text">
                    {parsedMeaning?.primary ?? currentCard.meaning}
                  </p>
                )}
              </div>
            )}

            {(direction === 'both' || direction === 'meaning_to_word') && (
              <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
                <span>Word</span>
                <input
                  autoFocus
                  value={wordInput}
                  onChange={(e) => setWordInput(e.target.value)}
                  placeholder="Type the word…"
                  className="sanzar-input text-sm"
                />
              </label>
            )}

            {(direction === 'both' || direction === 'word_to_meaning') && (
              <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
                <span>Meaning</span>
                <input
                  autoFocus={direction === 'word_to_meaning'}
                  value={meaningInput}
                  onChange={(e) => setMeaningInput(e.target.value)}
                  placeholder="Type the meaning…"
                  className="sanzar-input text-sm"
                />
              </label>
            )}

            <div className="flex items-center justify-end pt-1">
              <button
                type="submit"
                className="px-5 py-2.5 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold hover:opacity-95 transition"
              >
                Check Answer
              </button>
            </div>
          </form>
        )}

        {/* DAILY CAP PROMPT (25/day + 5 more) */}
        {phase === 'cap_prompt' && (
          <div className="p-5 rounded-2xl bg-sanzar-surface2/80 border border-sanzar-border text-center space-y-3">
            <Flame className="w-7 h-7 text-sanzar-warning mx-auto" />
            <h3 className="font-bold text-base">Daily Goal Reached ({learnedToday})</h3>
            <p className="text-xs text-sanzar-text2">
              You hit today&apos;s {dailyAllowance}-card cap. Unlock <strong>+{DAILY_EXTENSION_BATCH} more</strong>?
            </p>
            <div className="flex items-center justify-center gap-2 pt-1">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 rounded-xl border border-sanzar-border text-xs font-semibold"
              >
                Done
              </button>
              <button
                type="button"
                onClick={handleExtendAllowance}
                className="px-4 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold inline-flex items-center gap-1"
              >
                <Plus className="w-3.5 h-3.5" /> Add +{DAILY_EXTENSION_BATCH}
              </button>
            </div>
          </div>
        )}

        {/* DONE */}
        {phase === 'done' && (
          <div className="p-5 rounded-2xl bg-sanzar-primarySoft/50 border border-sanzar-primary/25 text-center space-y-3">
            <CheckCircle2 className="w-8 h-8 text-sanzar-primary mx-auto" />
            <h3 className="font-bold text-base">Session Complete</h3>
            <p className="text-xs text-sanzar-text2">
              {bannerNote || 'Your review schedule has been updated.'}
            </p>
            <button
              type="button"
              onClick={onClose}
              className="px-5 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold"
            >
              Close
            </button>
          </div>
        )}
      </div>
    </Modal>
  );
};

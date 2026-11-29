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
  const [revealSecLeft, setRevealSecLeft] = useState<number>(10);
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

  // Countdown during reveal phase (10s -> 5s -> 3s)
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
    setMode(nextMode);
    setCurrentCard(card);
    setDirection(nextDir);
    setMistakesOnCard(mistakes);
    setWordInput('');
    setMeaningInput('');
    setFeedback(null);
    setRevealSecLeft(revealSecondsForMistakes(mistakes));
    setPhase('reveal');
  };

  const startNextLesson = (stateOverride?: RecallPersistedState, skipId?: string) => {
    const st = stateOverride ?? persisted;
    const learnedCount = countNewLearnedToday(st);
    const allowance = getDailyAllowance(st);
    const pool = cards.filter((c) => !st.learnedTimestamps[c.id]);

    if (pool.length === 0) {
      setBannerNote('All saved vocabulary cards have been mastered!');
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
      // Skipping during review counts as missed
      const step = advanceReviewBatch(batch, true);
      handleBatchStep(step);
    }
  };

  const handleBatchStep = (step: ReturnType<typeof advanceReviewBatch>) => {
    setBatch(step.batch);
    if (step.action === 'complete') {
      const updated = markReviewComplete(persisted, due.threeDayDue, due.sevenDayDue);
      updatePersisted(updated);
      setBannerNote('Review batch completed!');
      setPhase('done');
      return;
    }
    if (step.action === 'correction') {
      setBannerNote('Missed >40% — Correction Pass started! Repeat missed words until mastered.');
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
      setFeedback(`Not quite — study again for ${reReveal}s (mistake #${nextMistakes}).`);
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

  return (
    <Modal title="Timed Recall & Spaced Review" onClose={onClose}>
      <div className="space-y-4">
        {/* Status strip */}
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="sanzar-pill text-[11px] bg-sanzar-primarySoft text-sanzar-primary">
              Today: {learnedToday} / {dailyAllowance} new
            </span>
            {due.queue.length > 0 && (
              <span className="sanzar-pill text-[11px] bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/25">
                {due.queue.length} due ({due.reason})
              </span>
            )}
          </div>
          <span className="text-sanzar-muted font-medium">10s → 5s → 3s · &gt;40% retry</span>
        </div>

        {bannerNote && (
          <div className="p-3 rounded-xl bg-amber-500/12 border border-amber-500/30 text-xs font-semibold text-amber-800 dark:text-amber-200 flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>{bannerNote}</span>
          </div>
        )}

        {/* IDLE LANDING */}
        {phase === 'idle' && (
          <div className="space-y-4">
            <p className="text-xs text-sanzar-text2 leading-relaxed">
              Study each word for <strong>10 seconds</strong>, then type the answer from memory. Mistakes re-reveal for{' '}
              <strong>5s</strong> then <strong>3s</strong>. Daily, 3-day, and 7-day reviews trigger a correction loop
              whenever more than <strong>40%</strong> of words are missed.
            </p>
            <div className="grid sm:grid-cols-2 gap-3">
              <button
                type="button"
                disabled={unlearnedCards.length === 0}
                onClick={() => startNextLesson()}
                className="p-4 rounded-2xl bg-sanzar-primary text-sanzar-onPrimary text-left space-y-1 hover:opacity-95 transition disabled:opacity-45"
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-sm">Learn New Words</span>
                  <Sparkles className="w-4 h-4" />
                </div>
                <p className="text-[11px] opacity-85">
                  {unlearnedCards.length} unlearned · recalls both word &amp; meaning
                </p>
              </button>

              <button
                type="button"
                disabled={cards.length === 0}
                onClick={startReviewSession}
                className="p-4 rounded-2xl border border-sanzar-border bg-sanzar-surface2 text-left space-y-1 hover:border-sanzar-primary/50 transition disabled:opacity-45"
              >
                <div className="flex items-center justify-between">
                  <span className="font-bold text-sm">
                    {due.queue.length > 0 ? `Start Due Review (${due.queue.length})` : `Practice Review (${cards.length})`}
                  </span>
                  <RefreshCw className="w-4 h-4 text-sanzar-primary" />
                </div>
                <p className="text-[11px] text-sanzar-muted">
                  {due.reason ? `${due.reason} queue` : 'Random bidirectional review · >40% correction pass'}
                </p>
              </button>
            </div>
          </div>
        )}

        {/* REVEAL PHASE (10s / 5s / 3s) */}
        {phase === 'reveal' && currentCard && (
          <div className="space-y-4">
            <div className="flex items-center justify-between text-xs">
              <span className="font-bold text-sanzar-primary inline-flex items-center gap-1.5">
                <Clock className="w-4 h-4" /> Memorize for {revealSecLeft}s
              </span>
              {mode === 'review' && batch && (
                <span className="text-sanzar-muted font-semibold">
                  {batch.correctionPass ? 'Correction Pass · ' : ''}
                  {batch.queue.length} left
                </span>
              )}
            </div>

            {feedback && (
              <p className="text-xs font-semibold text-sanzar-danger bg-sanzar-danger/10 border border-sanzar-danger/25 rounded-xl px-3 py-2">
                {feedback}
              </p>
            )}

            <div className="p-6 rounded-2xl bg-sanzar-surface2 border border-sanzar-border text-center space-y-2">
              <div className="flex items-center justify-center gap-2">
                <p className="text-3xl font-black tracking-tight">{currentCard.word}</p>
                {onSpeak && (
                  <button
                    type="button"
                    onClick={() => onSpeak(currentCard.word, currentCard.lang)}
                    className="p-1.5 rounded-lg hover:bg-sanzar-primarySoft text-sanzar-primary"
                    title="Pronounce"
                  >
                    <Volume2 className="w-4 h-4" />
                  </button>
                )}
              </div>
              {currentCard.phonetic && (
                <p className="text-sm font-semibold text-sanzar-primary">{currentCard.phonetic}</p>
              )}
              {currentCard.partOfSpeech && (
                <span className="sanzar-pill text-[11px]">{currentCard.partOfSpeech}</span>
              )}
              <p className="text-base font-bold text-sanzar-text pt-2">{currentCard.meaning}</p>
            </div>

            <div className="flex items-center justify-between gap-2">
              <button
                type="button"
                onClick={handleNextOrSkip}
                className="px-3.5 py-2 rounded-xl border border-sanzar-border text-xs font-semibold inline-flex items-center gap-1.5 hover:bg-sanzar-surface2"
              >
                <FastForward className="w-3.5 h-3.5" /> Skip / Next Card
              </button>
              <button
                type="button"
                onClick={() => setPhase('answer')}
                className="px-4 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold"
              >
                I&apos;m Ready Now
              </button>
            </div>
          </div>
        )}

        {/* ANSWER PHASE (Hidden Source) */}
        {phase === 'answer' && currentCard && (
          <form onSubmit={handleSubmitAnswer} className="space-y-4">
            <div className="p-4 rounded-2xl bg-sanzar-surface2 border border-sanzar-border space-y-1">
              <p className="text-[11px] font-bold uppercase tracking-wider text-sanzar-muted">
                {direction === 'both'
                  ? 'Recall both Word & Meaning'
                  : direction === 'word_to_meaning'
                    ? 'Type the Meaning for:'
                    : 'Type the Word for:'}
              </p>
              {direction === 'word_to_meaning' && (
                <p className="text-2xl font-black">{currentCard.word}</p>
              )}
              {direction === 'meaning_to_word' && (
                <p className="text-lg font-bold">{currentCard.meaning}</p>
              )}
              {direction === 'both' && (
                <p className="text-xs text-sanzar-text2">
                  Source hidden — type both the exact word and its meaning from memory.
                </p>
              )}
            </div>

            {(direction === 'both' || direction === 'meaning_to_word') && (
              <label className="block space-y-1 text-xs font-semibold">
                <span>Word</span>
                <input
                  autoFocus
                  value={wordInput}
                  onChange={(e) => setWordInput(e.target.value)}
                  placeholder="Type the exact word…"
                  className="sanzar-input text-sm"
                />
              </label>
            )}

            {(direction === 'both' || direction === 'word_to_meaning') && (
              <label className="block space-y-1 text-xs font-semibold">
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

            <div className="flex items-center justify-end gap-2">
              <button
                type="submit"
                className="px-5 py-2.5 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold"
              >
                Check Answer
              </button>
            </div>
          </form>
        )}

        {/* DAILY CAP PROMPT (25/day + 5 more) */}
        {phase === 'cap_prompt' && (
          <div className="p-5 rounded-2xl bg-sanzar-surface2 border border-sanzar-border text-center space-y-3">
            <Flame className="w-8 h-8 text-sanzar-warning mx-auto" />
            <h3 className="font-extrabold text-base">Daily Goal Reached ({learnedToday} words)!</h3>
            <p className="text-xs text-sanzar-text2">
              You hit today&apos;s {dailyAllowance}-word cap. Would you like to unlock{' '}
              <strong>+{DAILY_EXTENSION_BATCH} more</strong> new words today?
            </p>
            <div className="flex items-center justify-center gap-2 pt-1">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 rounded-xl border border-sanzar-border text-xs font-semibold"
              >
                Done for Today
              </button>
              <button
                type="button"
                onClick={handleExtendAllowance}
                className="px-4 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold inline-flex items-center gap-1"
              >
                <Plus className="w-3.5 h-3.5" /> Add +{DAILY_EXTENSION_BATCH} Words
              </button>
            </div>
          </div>
        )}

        {/* DONE */}
        {phase === 'done' && (
          <div className="p-5 rounded-2xl bg-sanzar-primarySoft/50 border border-sanzar-primary/25 text-center space-y-3">
            <CheckCircle2 className="w-9 h-9 text-sanzar-primary mx-auto" />
            <h3 className="font-extrabold text-base">Session Complete!</h3>
            <p className="text-xs text-sanzar-text2">
              {bannerNote || 'Great work! Your spaced review schedule has been updated.'}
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

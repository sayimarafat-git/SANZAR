import type { DictLangCode, DictionaryEntry } from './models';

export type WritingStudioKind = 'latin' | 'hanzi' | 'bangla' | 'none';

export const BIPA_CEFR_LEVELS: string[] = [
  'BIPA 1 / A1',
  'BIPA 2 / A2',
  'BIPA 3 / B1',
  'BIPA 4 / B2',
  'BIPA 5 / C1',
];

export interface DictionaryLanguageMeta {
  code: DictLangCode;
  dbCode: string;
  label: string;
  nativeLabel: string;
  short: string;
  levelLabel: string;
  levels: string[];
  meaningTextClass: string;
  badgeClass: string;
  ttsLang: string;
  writingStudio: WritingStudioKind;
  dir: 'ltr' | 'rtl';
  alwaysVisible: boolean;
}

/**
 * Central registry of supported dictionary & translation languages.
 * Adding a new language here automatically wires it into filters, cards, modals, TTS, and Admin.
 */
export const DICTIONARY_LANGUAGES: readonly DictionaryLanguageMeta[] = [
  {
    code: 'zh-Hans',
    dbCode: 'zh',
    label: 'Chinese',
    nativeLabel: '简体中文',
    short: '中文',
    levelLabel: 'HSK Level',
    levels: ['HSK 1', 'HSK 2', 'HSK 3', 'HSK 4', 'HSK 5', 'HSK 6'],
    meaningTextClass: 'text-emerald-600 dark:text-emerald-400',
    badgeClass: 'bg-emerald-500/12 text-emerald-700 dark:text-emerald-300 border-emerald-500/25',
    ttsLang: 'zh-CN',
    writingStudio: 'hanzi',
    dir: 'ltr',
    alwaysVisible: true,
  },
  {
    code: 'en',
    dbCode: 'en',
    label: 'English',
    nativeLabel: 'English',
    short: 'EN',
    levelLabel: 'CEFR Level',
    levels: ['A1', 'A2', 'B1', 'B2', 'C1'],
    meaningTextClass: 'text-sky-600 dark:text-sky-400',
    badgeClass: 'bg-sky-500/12 text-sky-700 dark:text-sky-300 border-sky-500/25',
    ttsLang: 'en-US',
    writingStudio: 'latin',
    dir: 'ltr',
    alwaysVisible: true,
  },
  {
    code: 'bn',
    dbCode: 'bn',
    label: 'Bangla',
    nativeLabel: 'বাংলা',
    short: 'BN',
    levelLabel: 'CEFR Level',
    levels: ['A1', 'A2', 'B1', 'B2', 'C1'],
    meaningTextClass: 'text-amber-600 dark:text-amber-400',
    badgeClass: 'bg-amber-500/12 text-amber-700 dark:text-amber-300 border-amber-500/25',
    ttsLang: 'bn-BD',
    writingStudio: 'bangla',
    dir: 'ltr',
    alwaysVisible: false,
  },
  {
    code: 'id',
    dbCode: 'id',
    label: 'Indonesian',
    nativeLabel: 'Bahasa Indonesia',
    short: 'ID',
    levelLabel: 'BIPA / CEFR Level',
    levels: BIPA_CEFR_LEVELS,
    meaningTextClass: 'text-rose-600 dark:text-rose-400',
    badgeClass: 'bg-rose-500/12 text-rose-700 dark:text-rose-300 border-rose-500/25',
    ttsLang: 'id-ID',
    writingStudio: 'latin',
    dir: 'ltr',
    alwaysVisible: false,
  },
  {
    code: 'ur',
    dbCode: 'ur',
    label: 'Urdu',
    nativeLabel: 'اردو',
    short: 'UR',
    levelLabel: 'CEFR Level',
    levels: ['A1', 'A2', 'B1', 'B2', 'C1'],
    meaningTextClass: 'text-violet-600 dark:text-violet-400',
    badgeClass: 'bg-violet-500/12 text-violet-700 dark:text-violet-300 border-violet-500/25',
    ttsLang: 'ur-PK',
    writingStudio: 'none',
    dir: 'rtl',
    alwaysVisible: false,
  },
];

export function getDictionaryLanguage(codeOrDbCode: string): DictionaryLanguageMeta | undefined {
  const normalized = codeOrDbCode.trim().toLowerCase();
  return DICTIONARY_LANGUAGES.find(
    (l) => l.code.toLowerCase() === normalized || l.dbCode.toLowerCase() === normalized
  );
}

export function isDictLangCode(value: string | null | undefined): value is DictLangCode {
  if (!value) return false;
  return DICTIONARY_LANGUAGES.some((l) => l.code === value);
}

export function getEntryMeaning(entry: DictionaryEntry, code: DictLangCode): string {
  const dbCode = code === 'zh-Hans' ? 'zh' : code;
  const fromMap = entry.meanings?.[dbCode] || entry.meanings?.[code];
  if (fromMap && fromMap.trim()) return fromMap;
  if (code === 'en') return entry.meaning_en || '';
  if (code === 'zh-Hans') return entry.meaning_zh || '';
  if (code === 'bn') return entry.meaning_bn || '';
  if (code === 'id') return entry.meaning_id || '';
  if (code === 'ur') return entry.meaning_ur || '';
  return '';
}

export interface VisibleMeaningOptions {
  entry: DictionaryEntry;
  uiLang: string;
  profileLocale?: string | null;
  userSelectedTargetLang?: DictLangCode | null;
  langFilter?: 'all' | DictLangCode;
  searchQuery?: string;
}

/**
 * Rule: Chinese + English forever when non-empty; regional/other languages ONLY when
 * matching the user's native/UI language, explicitly selected as translation target,
 * explicitly filtered in the dictionary, or directly matched by a search query (>= 2 chars).
 */
export function getVisibleMeaningLanguages(opts: VisibleMeaningOptions): DictionaryLanguageMeta[] {
  const { entry, uiLang, profileLocale, userSelectedTargetLang, langFilter, searchQuery } = opts;
  const trimmedQuery = (searchQuery ?? '').trim().toLowerCase();

  return DICTIONARY_LANGUAGES.filter((lang) => {
    const meaning = getEntryMeaning(entry, lang.code).trim();
    if (!meaning) return false;

    if (lang.alwaysVisible) return true;

    const matchesNative =
      uiLang === lang.dbCode ||
      uiLang === lang.code ||
      profileLocale === lang.dbCode ||
      profileLocale === lang.code;
    const matchesTarget = userSelectedTargetLang === lang.code;
    const matchesFilter = langFilter === lang.code;
    const matchesSearch = trimmedQuery.length >= 2 && meaning.toLowerCase().includes(trimmedQuery);

    return matchesNative || matchesTarget || matchesFilter || matchesSearch;
  });
}

export function getDefaultTargetLang(uiLang: string, profileLocale?: string | null): DictLangCode {
  const regionalFromLocale = DICTIONARY_LANGUAGES.find(
    (l) => !l.alwaysVisible && (profileLocale === l.dbCode || profileLocale === l.code)
  );
  if (regionalFromLocale) return regionalFromLocale.code;

  const regionalFromUi = DICTIONARY_LANGUAGES.find(
    (l) => !l.alwaysVisible && (uiLang === l.dbCode || uiLang === l.code)
  );
  if (regionalFromUi) return regionalFromUi.code;

  const active = uiLang === 'zh' || uiLang === 'zh-Hans' ? uiLang : profileLocale || uiLang;
  if (active === 'zh' || active === 'zh-Hans') return 'en';
  return 'zh-Hans';
}

/**
 * Extensible language registry & normalization helpers for SANZAR.
 * Core 4 UI/study languages keep dedicated columns (`meaning_en/bn/zh/id`)
 * while any additional ISO language codes live in `meanings_json` and
 * `dictionary_entries.language` / `grammar_rules.language` accept any valid code.
 */

export const CORE_MEANING_COLS = {
  en: 'meaning_en',
  bn: 'meaning_bn',
  zh: 'meaning_zh',
  id: 'meaning_id',
};

export const SUPPORTED_UI_LOCALES = new Set(['en', 'zh', 'bn', 'id', 'ur']);

export const KNOWN_LANG_CODES = new Set([
  'en', 'bn', 'zh', 'id',
  'ar', 'ms', 'vi', 'th', 'ru', 'ur', 'hi', 'es', 'fr', 'de', 'ja', 'ko', 'pt', 'tr',
  'af', 'am', 'az', 'be', 'bg', 'bs', 'ca', 'cs', 'cy', 'da', 'el', 'et', 'eu', 'fa',
  'fi', 'ga', 'gl', 'gu', 'ha', 'he', 'hr', 'hu', 'hy', 'is', 'it', 'ka', 'kk', 'km',
  'kn', 'ku', 'ky', 'lo', 'lt', 'lv', 'mk', 'ml', 'mn', 'mr', 'mt', 'my', 'ne', 'nl',
  'no', 'nb', 'nn', 'or', 'pa', 'pl', 'ps', 'ro', 'si', 'sk', 'sl', 'so', 'sq', 'sr',
  'sv', 'sw', 'ta', 'te', 'tg', 'tl', 'uk', 'uz', 'yo', 'zu', 'fil', 'yue', 'nan',
]);

/**
 * Normalizes an incoming language identifier to canonical API form.
 * Preserves 'en' | 'bn' | 'zh-Hans' | 'id' and accepts registered ISO 639-1/2 codes.
 */
export function normalizeApiLang(raw) {
  const v = String(raw || '').trim().toLowerCase();
  if (!v) return null;
  if (v === 'en' || v === 'english') return 'en';
  if (v === 'bn' || v === 'bangla' || v === 'bengali') return 'bn';
  if (v === 'zh' || v === 'zh-hans' || v === 'zh-cn' || v === 'chinese') return 'zh-Hans';
  if (v === 'id' || v === 'indonesian' || v === 'bahasa' || v === 'bahasa indonesia') return 'id';
  if (v === 'ur' || v === 'urdu' || v === 'اردو') return 'ur';
  if (/^[a-z]{2,3}$/.test(v) && KNOWN_LANG_CODES.has(v)) return v;
  return null;
}

/**
 * Maps a canonical API language code to its D1 storage code ('zh-Hans' -> 'zh').
 */
export function toDbLang(raw) {
  const norm = normalizeApiLang(raw);
  if (!norm) return null;
  return norm === 'zh-Hans' ? 'zh' : norm;
}

/**
 * Builds a unified `{ [langCode]: meaning }` map from a dictionary_entries row,
 * combining core `meaning_*` columns with `meanings_json` (non-empty strings only).
 */
export function extractMeaningsMap(row) {
  if (!row || typeof row !== 'object') return {};
  const out = {};
  for (const [lang, col] of Object.entries(CORE_MEANING_COLS)) {
    const val = typeof row[col] === 'string' ? row[col].trim() : '';
    if (val) out[lang] = val;
  }
  let extra = {};
  if (typeof row.meanings_json === 'string' && row.meanings_json.trim()) {
    try {
      const parsed = JSON.parse(row.meanings_json);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        extra = parsed;
      }
    } catch {
      extra = {};
    }
  } else if (row.meanings_json && typeof row.meanings_json === 'object' && !Array.isArray(row.meanings_json)) {
    extra = row.meanings_json;
  }
  for (const [k, v] of Object.entries(extra)) {
    if (typeof v !== 'string') continue;
    const val = v.trim();
    if (!val) continue;
    if (!(k in CORE_MEANING_COLS) || !out[k]) {
      out[k] = val;
    }
  }
  return out;
}

/**
 * Normalizes incoming `meanings` object and `meaning_<code>` fields into
 * core columns (`meaning_en`, `meaning_bn`, `meaning_zh`, `meaning_id`) and
 * `meanings_json` for any additional languages.
 */
export function normalizeIncomingMeanings(input, { maxLen = 500 } = {}) {
  const merged = {};
  if (input?.meanings && typeof input.meanings === 'object' && !Array.isArray(input.meanings)) {
    for (const [rawCode, rawVal] of Object.entries(input.meanings)) {
      const code = toDbLang(rawCode);
      if (!code || typeof rawVal !== 'string') continue;
      const val = rawVal.trim().slice(0, maxLen);
      if (val) merged[code] = val;
    }
  }
  if (input && typeof input === 'object') {
    for (const [key, rawVal] of Object.entries(input)) {
      if (!key.startsWith('meaning_') || typeof rawVal !== 'string') continue;
      const code = toDbLang(key.slice('meaning_'.length));
      if (!code) continue;
      const val = rawVal.trim().slice(0, maxLen);
      if (val) merged[code] = val;
    }
  }
  const extra = {};
  for (const [code, val] of Object.entries(merged)) {
    if (!(code in CORE_MEANING_COLS) && val) {
      extra[code] = val;
    }
  }
  return {
    meaning_en: merged.en || '',
    meaning_bn: merged.bn || '',
    meaning_zh: merged.zh || '',
    meaning_id: merged.id || '',
    meanings_json: JSON.stringify(extra),
  };
}

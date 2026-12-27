import { DEFAULT_LOCALE, SUPPORTED_LOCALES, type LocaleCode } from './locales';
import { en, type TranslationDict, type TranslationKey } from './translations/en';
import { ja } from './translations/ja';
import { zhCN } from './translations/zhCN';
import { zhTW } from './translations/zhTW';
import { es } from './translations/es';
import { ptBR } from './translations/ptBR';
import { ru } from './translations/ru';
import { de } from './translations/de';
import { fr } from './translations/fr';

export const TRANSLATIONS: Record<LocaleCode, TranslationDict> = {
  en,
  ja,
  'zh-CN': zhCN,
  'zh-TW': zhTW,
  es,
  'pt-BR': ptBR,
  ru,
  de,
  fr,
};

export function t(key: TranslationKey, locale: LocaleCode = DEFAULT_LOCALE): string {
  return TRANSLATIONS[locale]?.[key] ?? en[key];
}

export { DEFAULT_LOCALE, SUPPORTED_LOCALES, type LocaleCode, type TranslationDict, type TranslationKey };

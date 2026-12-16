import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import cs from './locales/cs.json' with { type: 'json' };
import en from './locales/en.json' with { type: 'json' };

const savedLng =
  typeof window !== 'undefined' ? window.localStorage.getItem('lang') || 'cs' : 'cs';

i18n.use(initReactI18next).init({
  resources: {
    cs: { translation: cs },
    en: { translation: en },
  },
  lng: savedLng,
  fallbackLng: 'en',
  keySeparator: false,
  interpolation: { escapeValue: false },
});

export default i18n;

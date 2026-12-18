import { useEffect, useState } from 'react';
import { currentUser, logout, login } from './api/auth';
import { useTranslation } from 'react-i18next';
import LoginForm from './LoginForm';
import Navbar from './Navbar';
import './Dashboard.css';

// Data pro sekci „3 kroky“ – klíče odkazují na překlady (i18n)
const STEPS = [
  {
    number: '01',
    titleKey: 'dashboard.steps.1.title',
    descriptionKey: 'dashboard.steps.1.desc',
  },
  {
    number: '02',
    titleKey: 'dashboard.steps.2.title',
    descriptionKey: 'dashboard.steps.2.desc',
  },
  {
    number: '03',
    titleKey: 'dashboard.steps.3.title',
    descriptionKey: 'dashboard.steps.3.desc',
  },
];

// Seznam nahrazovaných nástrojů a jejich nových ekvivalentů v aplikaci
const REPLACED_TOOLS = [
  {
    oldKey: 'dashboard.tools.1.old',
    newKey: 'dashboard.tools.1.new',
  },
  {
    oldKey: 'dashboard.tools.2.old',
    newKey: 'dashboard.tools.2.new',
  },
  {
    oldKey: 'dashboard.tools.3.old',
    newKey: 'dashboard.tools.3.new',
  },
  {
    oldKey: 'dashboard.tools.4.old',
    newKey: 'dashboard.tools.4.new',
  },
  {
    oldKey: 'dashboard.tools.5.old',
    newKey: 'dashboard.tools.5.new',
  },
];

// Hlavní funkční oblasti aplikace (správa uživatelů a událostí) včetně podřízených funkcí
const AREAS = [
  {
    id: 'users',
    tagKey: 'dashboard.areas.users.tag',
    titleKey: 'dashboard.areas.users.title',
    subtitleKey: 'dashboard.areas.users.subtitle',
    features: [
      {
        titleKey: 'dashboard.areas.users.f1.title',
        descriptionKey: 'dashboard.areas.users.f1.desc',
      },
      {
        titleKey: 'dashboard.areas.users.f2.title',
        descriptionKey: 'dashboard.areas.users.f2.desc',
      },
      {
        titleKey: 'dashboard.areas.users.f3.title',
        descriptionKey: 'dashboard.areas.users.f3.desc',
      },
      {
        titleKey: 'dashboard.areas.users.f4.title',
        descriptionKey: 'dashboard.areas.users.f4.desc',
      },
    ],
  },
  {
    id: 'events',
    tagKey: 'dashboard.areas.events.tag',
    titleKey: 'dashboard.areas.events.title',
    subtitleKey: 'dashboard.areas.events.subtitle',
    features: [
      {
        titleKey: 'dashboard.areas.events.f1.title',
        descriptionKey: 'dashboard.areas.events.f1.desc',
      },
      {
        titleKey: 'dashboard.areas.events.f2.title',
        descriptionKey: 'dashboard.areas.events.f2.desc',
      },
      {
        titleKey: 'dashboard.areas.events.f3.title',
        descriptionKey: 'dashboard.areas.events.f3.desc',
      },
      {
        titleKey: 'dashboard.areas.events.f4.title',
        descriptionKey: 'dashboard.areas.events.f4.desc',
      },
    ],
  },
];

// Klíče položek popisujících, pro koho je aplikace určena
const AUDIENCE_KEYS = [
  'dashboard.audience.1',
  'dashboard.audience.2',
  'dashboard.audience.3',
  'dashboard.audience.4',
  'dashboard.audience.5',
];

export default function Dashboard() {
  // Funkce t() překládá klíče podle aktuálně zvoleného jazyka
  const { t } = useTranslation();

  // Stav přihlášeného uživatele (null = nepřihlášen)
  const [user, setUser] = useState(null);
  // Chybová hláška při načítání uživatele nebo odhlašování
  const [error, setError] = useState('');
  // Řídí, zda je zobrazené modální okno s přihlašovacím formulářem
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  // Po načtení stránky zkusí zjistit aktuálně přihlášeného uživatele
  useEffect(() => {
    // Příznak zabrání aktualizaci stavu, pokud uživatel odejde ze stránky dříve, než doběhne požadavek
    let active = true;

    currentUser()
      .then((current) => {
        if (active) setUser(current);
      })
      .catch((err) => {
        console.error('Failed to load current user:', err);
        if (active) setError(err?.message || 'Failed to load current user.');
      });

    return () => {
      active = false;
    };
  }, []);

  // Odhlásí uživatele a vyčistí stav relace a případnou chybu
  async function handleLogout() {
    try {
      await logout();
      setUser(null);
      setError('');
    } catch (err) {
      console.error('Failed to sign out:', err);
      setError(err?.message || 'Failed to sign out.');
    }
  }

  // Po úspěšném přihlášení načte profil uživatele a zavře přihlašovací okno
  const handleLoginSuccess = async (email, password) => {
    await login(email, password);
    const loggedUser = await currentUser();
    setUser(loggedUser);
    setIsLoginOpen(false);
  };

  return (
    <div className="dashboard-layout">
      {/* Horní navigační lišta se stavem uživatele a akcemi pro přihlášení/odhlášení */}
      <Navbar
        user={user}
        error={error}
        handleLogout={handleLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
      />

      <main className="dashboard-main">
        <div className="sportmeet-wrapper">
          {/* Úvodní hero sekce s hlavním sdělením a tlačítky podle stavu přihlášení */}
          <section className="hero-section" aria-labelledby="hero-heading">
            <span className="hero-pill">{t('dashboard.heroPill')}</span>
            <h1 id="hero-heading" className="hero-title">
              {t('dashboard.heroTitlePrefix')}{' '}
              <span>{t('dashboard.heroTitleHighlight')}</span>
            </h1>
            <p className="hero-subtitle">{t('dashboard.heroSubtitle')}</p>
            <div className="hero-cta-row">
              {/* Nepřihlášený uživatel vidí přihlášení a registraci, přihlášený odhlášení */}
              {!user ? (
                <>
                  <button
                    type="button"
                    onClick={() => setIsLoginOpen(true)}
                    className="primary-action-btn cta-btn"
                  >
                    {t('dashboard.tile4')}
                  </button>
                  <a href="/register" className="secondary-action-btn cta-btn">
                    {t('dashboard.tile1')}
                  </a>
                </>
              ) : (
                <button
                  type="button"
                  onClick={handleLogout}
                  className="secondary-action-btn cta-btn"
                >
                  {t('dashboard.logout')}
                </button>
              )}
            </div>
          </section>

          {/* Sekce představující základní kroky práce v aplikaci */}
          <section className="steps-section" aria-labelledby="steps-heading">
            <div className="section-intro">
              <span className="section-eyebrow">{t('dashboard.steps.eyebrow')}</span>
              <h2 id="steps-heading">{t('dashboard.steps.heading')}</h2>
              <p className="section-subtitle-center">{t('dashboard.steps.subtitle')}</p>
            </div>

            <div className="steps-grid">
              {STEPS.map((step) => (
                <article key={step.number} className="step-card">
                  <span className="step-badge" aria-hidden="true">
                    {step.number}
                  </span>
                  <h3>{t(step.titleKey)}</h3>
                  <p>{t(step.descriptionKey)}</p>
                </article>
              ))}
            </div>
          </section>

          {/* Sekce ukazující, jaké starší nástroje aplikace nahrazuje */}
          <section className="tools-section" aria-labelledby="tools-heading">
            <div className="section-intro">
              <span className="section-eyebrow">{t('dashboard.tools.eyebrow')}</span>
              <h2 id="tools-heading">{t('dashboard.tools.heading')}</h2>
              <p>{t('dashboard.tools.subtitle')}</p>
            </div>

            <div className="tools-replaced-grid">
              {REPLACED_TOOLS.map((item) => (
                <div key={item.oldKey} className="tool-mini-card">
                  <span className="tool-mini-title">{t(item.oldKey)}</span>
                  <span className="tool-arrow" aria-hidden="true">↓</span>
                  <span className="tool-mini-desc">{t(item.newKey)}</span>
                </div>
              ))}
            </div>
          </section>

          {/* Přehled hlavních funkcí rozdělený podle oblastí (uživatelé / události) */}
          <section className="areas-section" aria-labelledby="areas-heading">
            <div className="section-intro section-intro--spaced">
              <span className="section-eyebrow">{t('dashboard.areas.eyebrow')}</span>
              <h2 id="areas-heading">{t('dashboard.areas.heading')}</h2>
              <p>{t('dashboard.areas.subtitle')}</p>
            </div>

            <div className="areas-grid">
              {AREAS.map((area) => (
                <article key={area.id} className="area-box">
                  <div className="area-box-header">
                    <span className="area-tag">{t(area.tagKey)}</span>
                    <div className="area-icon-title">
                      <h3>{t(area.titleKey)}</h3>
                    </div>
                    <p>{t(area.subtitleKey)}</p>
                  </div>

                  <div className="area-feature-list">
                    {area.features.map((feature) => (
                      <div key={feature.titleKey} className="feature-item">
                        <h4>{t(feature.titleKey)}</h4>
                        <p>{t(feature.descriptionKey)}</p>
                      </div>
                    ))}
                  </div>
                </article>
              ))}
            </div>
          </section>

          {/* Sekce cílových skupin, pro které je platforma určena */}
          <section className="audience-section" aria-labelledby="audience-heading">
            <h2 id="audience-heading" className="section-title-center">
              {t('dashboard.audience.heading')}
            </h2>
            <div className="audience-card">
              <ul className="audience-list">
                {AUDIENCE_KEYS.map((key) => (
                  <li key={key}>
                    <span className="audience-check" aria-hidden="true">✓</span>
                    <span>{t(key)}</span>
                  </li>
                ))}
              </ul>
            </div>
          </section>

          {/* Spodní výzva k akci pro hosty nebo informační box o aktivní relaci přihlášeného uživatele */}
          {!user ? (
            <section className="area-box cta-guest-box">
              <h3 className="cta-title">{t('dashboard.cta.title')}</h3>
              <p className="cta-subtitle">{t('dashboard.cta.subtitle')}</p>
              <div className="cta-actions">
                <button
                  type="button"
                  onClick={() => setIsLoginOpen(true)}
                  className="primary-action-btn cta-btn"
                >
                  {t('dashboard.tile4')}
                </button>
                <a href="/register" className="secondary-action-btn cta-btn">
                  {t('dashboard.tile1')}
                </a>
              </div>
            </section>
          ) : (
            <section className="area-box logged-user-box">
              <div>
                <span className="status-badge">{t('dashboard.session.badge')}</span>
                <h3 className="logged-user-title">
                  {t('dashboard.session.userLabel')} {user.displayName || user.email}
                </h3>
                <p className="logged-user-subtitle">{t('dashboard.session.subtitle')}</p>
              </div>
              <button
                type="button"
                className="secondary-action-btn cta-btn"
                onClick={handleLogout}
              >
                {t('dashboard.logout')}
              </button>
            </section>
          )}
        </div>
      </main>

      {/* Modální dialog pro přihlášení ovládaný stavem isLoginOpen */}
      <LoginForm
        isOpen={isLoginOpen}
        onClose={() => setIsLoginOpen(false)}
        onLoginSuccess={handleLoginSuccess}
      />
    </div>
  );
}
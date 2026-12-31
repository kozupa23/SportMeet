import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import './Navbar.css';

export default function Navbar({
  user,
  error,
  handleLogout,
  onOpenLogin,
  groupMenuItems,
  onSelectGroupAction,
  eventMenuItems,
  onSelectEventAction,
  onNavigateHome,
  pageActions = [],
}) {
  const { t } = useTranslation();

  // Stavy rozbalovacích menu pro skupiny, sportovní akce a kontextové akce stránky
  const [isGroupMenuOpen, setIsGroupMenuOpen] = useState(false);
  const [isEventMenuOpen, setIsEventMenuOpen] = useState(false);
  const [isPageActionsOpen, setIsPageActionsOpen] = useState(false);

  // Reference na dropdowny pro detekci kliknutí mimo ně
  const groupDropdownRef = useRef(null);
  const eventDropdownRef = useRef(null);
  const actionsDropdownRef = useRef(null);

  // Výchozí položky menu skupin, pokud nejsou předány z nadřazené komponenty
  const resolvedGroupMenuItems = groupMenuItems ?? [
    { id: 'detail', label: t('nav.group.detail'), path: '/groups/detail' },
    { id: 'create', label: t('nav.group.create'), path: '/groups/create' },
    { id: 'edit', label: t('nav.group.edit'), path: '/groups/edit' },
  ];

  // Výchozí položky menu sportovních akcí: Moje akce a založení jednorázové akce
  const resolvedEventMenuItems = eventMenuItems ?? [
    {
      id: 'my-events',
      label: t('nav.event.myEvents'),
      path: '/events/detail',
    },
    {
      id: 'create-one-time',
      label: t('nav.event.createOneTime'),
      path: '/events/create',
    },
  ];

  // Nabídky jsou dostupné přihlášenému uživateli
  const isGroupMenuVisible = Boolean(user) && isGroupMenuOpen;
  const isEventMenuVisible = Boolean(user) && isEventMenuOpen;
  const hasPageActions = Array.isArray(pageActions) && pageActions.length > 0;
  const isPageActionsVisible = hasPageActions && isPageActionsOpen;

  // Zavře otevřená menu při kliknutí mimo ně nebo po stisknutí klávesy Escape
  useEffect(() => {
    function handleClickOutside(event) {
      if (
        groupDropdownRef.current &&
        !groupDropdownRef.current.contains(event.target)
      ) {
        setIsGroupMenuOpen(false);
      }
      if (
        eventDropdownRef.current &&
        !eventDropdownRef.current.contains(event.target)
      ) {
        setIsEventMenuOpen(false);
      }
      if (
        actionsDropdownRef.current &&
        !actionsDropdownRef.current.contains(event.target)
      ) {
        setIsPageActionsOpen(false);
      }
    }

    function handleKeyDown(event) {
      if (event.key === 'Escape') {
        setIsGroupMenuOpen(false);
        setIsEventMenuOpen(false);
        setIsPageActionsOpen(false);
      }
    }

    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  // Navigace na domovskou stránku (využije vlastní handler, pokud je předán)
  const handleGoHome = (event) => {
    if (typeof onNavigateHome === 'function') {
      event.preventDefault();
      onNavigateHome();
      return;
    }
    window.location.assign('/');
  };

  // Zpracuje výběr položky ze seznamu akcí nad skupinami
  const handleGroupOptionClick = (item) => {
    setIsGroupMenuOpen(false);

    if (typeof onSelectGroupAction === 'function') {
      onSelectGroupAction(item);
      return;
    }

    if (item.path) {
      window.location.assign(item.path);
    }
  };

  // Zpracuje výběr položky ze seznamu sportovních akcí
  const handleEventOptionClick = (item) => {
    setIsEventMenuOpen(false);

    if (typeof onSelectEventAction === 'function') {
      onSelectEventAction(item);
      return;
    }

    if (item.path) {
      window.location.assign(item.path);
    }
  };

  // Spustí vybranou akci aktuální stránky a zavře menu
  const handlePageActionClick = (action) => {
    if (action.disabled) return;
    setIsPageActionsOpen(false);
    if (typeof action.onClick === 'function') {
      action.onClick();
    }
  };

  return (
    <header className="dashboard-navbar">
      <div className="navbar-left">
        <a href="/" className="navbar-brand" onClick={handleGoHome}>
          <h2>{t('nav.brandName')}</h2>
        </a>

        <div className="navbar-nav-items">
          <button
            type="button"
            className="nav-home-btn"
            onClick={handleGoHome}
          >
            {t('nav.home')}
          </button>

          {/* Rozbalovací menu skupin se zobrazuje jen přihlášenému uživateli */}
          {user && (
            <div className="group-dropdown" ref={groupDropdownRef}>
              <button
                type="button"
                className={`group-dropdown-trigger ${isGroupMenuVisible ? 'open' : ''}`}
                aria-expanded={isGroupMenuVisible}
                aria-haspopup="menu"
                data-testid="navbar-group-trigger"
                onClick={() => {
                  setIsEventMenuOpen(false);
                  setIsPageActionsOpen(false);
                  setIsGroupMenuOpen((prev) => !prev);
                }}
              >
                <span>{t('nav.group')}</span>
                <span className="group-dropdown-chevron" aria-hidden="true">▾</span>
              </button>

              {isGroupMenuVisible && (
                <ul className="group-dropdown-menu" role="menu" data-testid="navbar-group-menu">
                  {resolvedGroupMenuItems.map((item) => (
                    <li key={item.id} role="none">
                      <button
                        type="button"
                        role="menuitem"
                        className="group-dropdown-item"
                        onClick={() => handleGroupOptionClick(item)}
                      >
                        {item.label}
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {/* Rozbalovací menu sportovních akcí vedle nabídky Skupina */}
          {user && (
            <div className="group-dropdown" ref={eventDropdownRef}>
              <button
                type="button"
                className={`group-dropdown-trigger ${isEventMenuVisible ? 'open' : ''}`}
                aria-expanded={isEventMenuVisible}
                aria-haspopup="menu"
                data-testid="navbar-events-trigger"
                onClick={() => {
                  setIsGroupMenuOpen(false);
                  setIsPageActionsOpen(false);
                  setIsEventMenuOpen((prev) => !prev);
                }}
              >
                <span>{t('nav.events')}</span>
                <span className="group-dropdown-chevron" aria-hidden="true">▾</span>
              </button>

              {isEventMenuVisible && (
                <ul className="group-dropdown-menu" role="menu" data-testid="navbar-events-menu">
                  {resolvedEventMenuItems.map((item) => (
                    <li key={item.id} role="none">
                      <button
                        type="button"
                        role="menuitem"
                        data-testid={`event-menu-item-${item.id}`}
                        className="group-dropdown-item"
                        onClick={() => handleEventOptionClick(item)}
                      >
                        {item.label}
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {/* Volitelné akce specifické pro aktuální stránku */}
          {hasPageActions && (
            <div className="group-dropdown" ref={actionsDropdownRef}>
              <button
                type="button"
                className={`group-dropdown-trigger ${isPageActionsVisible ? 'open' : ''}`}
                aria-expanded={isPageActionsVisible}
                aria-haspopup="menu"
                data-testid="navbar-actions-trigger"
                onClick={() => {
                  setIsGroupMenuOpen(false);
                  setIsEventMenuOpen(false);
                  setIsPageActionsOpen((prev) => !prev);
                }}
              >
                <span>{t('nav.actions')}</span>
                <span className="group-dropdown-chevron" aria-hidden="true">▾</span>
              </button>

              {isPageActionsVisible && (
                <ul
                  className="group-dropdown-menu"
                  role="menu"
                  data-testid="navbar-actions-menu"
                >
                  {pageActions.map((action) => (
                    <li key={action.id} role="none">
                      <button
                        type="button"
                        role="menuitem"
                        disabled={Boolean(action.disabled)}
                        data-testid={action.testId}
                        className={`group-dropdown-item ${
                          action.danger ? 'group-dropdown-item--danger' : ''
                        }`}
                        onClick={() => handlePageActionClick(action)}
                      >
                        {action.label}
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Středová část pro zobrazení globální chybové hlášky */}
      <div className="navbar-center">
        {error ? (
          <div className="dashboard-error-banner" role="alert">
            <span>⚠️</span> {error}
          </div>
        ) : null}
      </div>

      {/* Pravá část: údaje o přihlášeném uživateli a odhlášení, nebo tlačítka pro přihlášení/registraci */}
      <div className="navbar-actions">
        {user ? (
          <>
            <div className="navbar-user-card">
              <span className="user-info-single">
                {t('nav.loggedInAs')}{' '}
                <strong>{user.displayName || user.login || user.email}</strong>
              </span>
            </div>
            <button type="button" className="logout-btn-navbar" onClick={handleLogout}>
              {t('dashboard.logout')}
            </button>
          </>
        ) : (
          <>
            <button
              type="button"
              onClick={onOpenLogin}
              className="login-nav-btn"
            >
              <span>{t('dashboard.tile4')}</span>
            </button>

            <button
              type="button"
              onClick={() => window.location.assign('/register')}
              className="register-nav-btn primary"
            >
              <span>{t('dashboard.tile1')}</span>
            </button>
          </>
        )}
      </div>
    </header>
  );
}
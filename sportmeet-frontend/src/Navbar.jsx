import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import './Navbar.css';

/**
 * Konfigurace položek v menu "Skupina".
 * Pro přidání další možnosti stačí doplnit nový objekt do pole.
 */
const DEFAULT_GROUP_MENU_ITEMS = [
  { id: 'create', label: 'Založit skupinu', path: '/groups/create' },
  { id: 'detail', label: 'Detail skupiny', path: '/groups/detail' },
  { id: 'edit', label: 'Editovat skupinu', path: '/groups/edit' },
  /*{ id: 'add-member', label: 'Přidat člena', path: '/groups/members/add' },
  { id: 'remove-member', label: 'Odebrat člena', path: '/groups/members/remove' },*/
];

export default function Navbar({
  user,
  error,
  handleLogout,
  onOpenLogin,
  groupMenuItems = DEFAULT_GROUP_MENU_ITEMS,
  onSelectGroupAction,
  onNavigateHome,
  pageActions = [],
}) {
  const { t } = useTranslation();
  const [isGroupMenuOpen, setIsGroupMenuOpen] = useState(false);
  const [isPageActionsOpen, setIsPageActionsOpen] = useState(false);

  const groupDropdownRef = useRef(null);
  const actionsDropdownRef = useRef(null);

  const isGroupMenuVisible = Boolean(user) && isGroupMenuOpen;
  const hasPageActions = Array.isArray(pageActions) && pageActions.length > 0;
  const isPageActionsVisible = hasPageActions && isPageActionsOpen;

  // Zavření dropdownů při kliknutí mimo ně nebo klávesou Escape
  useEffect(() => {
    function handleClickOutside(event) {
      if (
        groupDropdownRef.current &&
        !groupDropdownRef.current.contains(event.target)
      ) {
        setIsGroupMenuOpen(false);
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

  const handleGoHome = (event) => {
    if (typeof onNavigateHome === 'function') {
      event.preventDefault();
      onNavigateHome();
      return;
    }
    window.location.assign('/');
  };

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

  const handlePageActionClick = (action) => {
    if (action.disabled) return;
    setIsPageActionsOpen(false);
    if (typeof action.onClick === 'function') {
      action.onClick();
    }
  };

  return (
    <header className="dashboard-navbar">
      {/* Vlevo: SportMeet + tlačítko Home + rozbalovací menu Skupina + rozbalovací menu Akce */}
      <div className="navbar-left">
        <a href="/" className="navbar-brand" onClick={handleGoHome}>
          <h2>{t('register.brandName')}</h2>
        </a>

        <div className="navbar-nav-items">
          <button
            type="button"
            className="nav-home-btn"
            onClick={handleGoHome}
          >
            Home
          </button>

          {user && (
            <div className="group-dropdown" ref={groupDropdownRef}>
              <button
                type="button"
                className={`group-dropdown-trigger ${isGroupMenuVisible ? 'open' : ''}`}
                aria-expanded={isGroupMenuVisible}
                aria-haspopup="menu"
                onClick={() => {
                  setIsPageActionsOpen(false);
                  setIsGroupMenuOpen((prev) => !prev);
                }}
              >
                <span>Skupina</span>
                <span className="group-dropdown-chevron" aria-hidden="true">▾</span>
              </button>

              {isGroupMenuVisible && (
                <ul className="group-dropdown-menu" role="menu">
                  {groupMenuItems.map((item) => (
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
                  setIsPageActionsOpen((prev) => !prev);
                }}
              >
                <span>Akce</span>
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

      {/* Uprostřed: Chybová hláška */}
      <div className="navbar-center">
        {error ? (
          <div className="dashboard-error-banner" role="alert">
            <span>⚠️</span> {error}
          </div>
        ) : null}
      </div>

      {/* Napravo: Přihlášený uživatel + tlačítka Přihlášení / Registrace nebo Odhlášení */}
      <div className="navbar-actions">
        {user ? (
          <>
            <div className="navbar-user-card">
              <span className="user-info-single">
                Přihlášený uživatel: <strong>{user.displayName || user.login || user.email}</strong>
              </span>
            </div>
            <button className="logout-btn-navbar" onClick={handleLogout}>
              {t('dashboard.logout')}
            </button>
          </>
        ) : (
          <>
            <button
              onClick={onOpenLogin}
              className="login-nav-btn"
            >
              <span>{t('dashboard.tile4')}</span>
            </button>

            <button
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
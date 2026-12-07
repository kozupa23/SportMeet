import { useTranslation } from 'react-i18next';
import './Navbar.css';

export default function Navbar({ user, error, handleLogout, onOpenLogin }) {
  const { t } = useTranslation();

  return (
    <header className="dashboard-navbar">
      {/* Vlevo: Název SportMeet */}
      <a href="/" className="navbar-brand">
        <h2>{t('register.brandName')}</h2>
      </a>

      {/* Uprostřed: Chybová hláška nebo přihlášený uživatel */}
      <div className="navbar-center">
        {error ? (
          <div className="dashboard-error-banner" role="alert">
            <span>⚠️</span> {error}
          </div>
        ) : user ? (
          <div className="navbar-user-card">
            <span className="user-info-single">
              Přihlášený uživatel: <strong>{user.displayName || user.login}</strong> ({user.email})
            </span>
          </div>
        ) : null}
      </div>

      {/* Napravo: Tlačítka Přihlášení / Registrace nebo Odhlášení */}
      <div className="navbar-actions">
        {user ? (
          <button className="logout-btn-navbar" onClick={handleLogout}>
            {t('dashboard.logout')}
          </button>
        ) : (
          <>
            <button 
              onClick={onOpenLogin} 
              className="login-nav-btn"
            >
              <span>{t('dashboard.tile4')}</span>
            </button>
            
            <button 
              onClick={() => window.location.href = '/register'} 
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
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import './LoginForm.css';

export default function LoginForm({ isOpen, onClose, onLoginSuccess }) {
  const { t } = useTranslation();
  const navigate = useNavigate();

  // Hodnoty zadané do přihlašovacího formuláře
  const [loginData, setLoginData] = useState({ email: '', password: '' });
  // Brání vícenásobnému odeslání formuláře během probíhajícího požadavku
  const [pending, setPending] = useState(false);
  // Chybová zpráva zobrazená při neúspěšném přihlášení
  const [loginError, setLoginError] = useState('');

  // Stavy pro přetahování (drag & drop) modálního okna po obrazovce
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragOffset, setDragOffset] = useState({ x: 0, y: 0 });

  // Pokud není okno otevřené, nic se nevykresluje
  if (!isOpen) return null;

  // Zahájí přetahování okna a uloží počáteční posun kurzoru vůči oknu
  const handleMouseDown = (e) => {
    setIsDragging(true);
    setDragOffset({
      x: e.clientX - position.x,
      y: e.clientY - position.y,
    });
  };

  // Přepočítá novou polohu okna při pohybu myši během přetahování
  const handleMouseMove = (e) => {
    if (!isDragging) return;
    setPosition({
      x: e.clientX - dragOffset.x,
      y: e.clientY - dragOffset.y,
    });
  };

  // Ukončí režim přetahování po uvolnění tlačítka myši
  const handleMouseUp = () => {
    setIsDragging(false);
  };

  // Odešle přihlašovací údaje a zpracuje výsledek nebo případnou chybu
  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;
    setLoginError('');
    setPending(true);
    try {
      await onLoginSuccess(loginData.email.trim(), loginData.password);
      setLoginData({ email: '', password: '' });
    } catch (err) {
      console.error('Login failed:', err);
      setLoginError(err?.message || t('common.unexpectedError'));
    } finally {
      setPending(false);
    }
  };

  // Zavře přihlašovací okno a přesměruje uživatele na registraci
  const handleGoToRegister = () => {
    onClose();
    navigate('/register');
  };

  return (
    <div
      className="modal-overlay"
      onMouseMove={handleMouseMove}
      onMouseUp={handleMouseUp}
      onClick={onClose}
    >
      {/* Kliknutí uvnitř okna nepropaguje zavření na pozadí (overlay) */}
      <div
        className="modal-content modern-card draggable-modal"
        style={{
          transform: `translate(${position.x}px, ${position.y}px)`,
          cursor: isDragging ? 'grabbing' : 'default',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Hlavička slouží jako úchop pro přesouvání modálního okna */}
        <div
          className="login-modal-header"
          onMouseDown={handleMouseDown}
          title={t('login.dragTitle')}
        >
          <h3>{t('login.title')}</h3>
          <span className="login-drag-hint" aria-hidden="true">
            ✥
          </span>
          <button
            type="button"
            className="login-close-btn"
            onClick={onClose}
            aria-label={t('common.closeModal')}
          >
            ✕
          </button>
        </div>

        {/* Informační banner s chybou přihlášení */}
        {loginError && (
          <div className="login-error-banner" role="alert">
            <span aria-hidden="true">⚠️</span>
            <span>{loginError}</span>
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <div className="login-form-group">
            <label htmlFor="login-email">{t('login.emailLabel')} *</label>
            <input
              id="login-email"
              type="text"
              placeholder={t('login.emailPlaceholder')}
              value={loginData.email}
              onChange={(e) => setLoginData({ ...loginData, email: e.target.value })}
              required
            />
          </div>

          <div className="login-form-group login-form-group--last">
            <label htmlFor="login-password">{t('login.passwordLabel')} *</label>
            <input
              id="login-password"
              type="password"
              placeholder={t('common.passwordPlaceholder')}
              value={loginData.password}
              onChange={(e) => setLoginData({ ...loginData, password: e.target.value })}
              required
            />
          </div>

          {/* Tlačítko je během odesílání deaktivované a zobrazuje průběh */}
          <button disabled={pending} type="submit" className="login-submit-btn">
            {pending ? `${t('login.submitBtn')}…` : t('login.submitBtn')}
          </button>
        </form>

        {/* Přechod na registrační stránku pro uživatele bez účtu */}
        <div className="login-register-link">
          <span>{t('login.noAccount')}</span>
          <button type="button" onClick={handleGoToRegister}>
            {t('login.goToRegister')}
          </button>
        </div>
      </div>
    </div>
  );
}
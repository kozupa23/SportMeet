import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import './LoginForm.css';

export default function LoginForm({ isOpen, onClose, onLoginSuccess }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [loginData, setLoginData] = useState({ email: '', password: '' });
  const [pending, setPending] = useState(false);
  const [loginError, setLoginError] = useState('');

  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragOffset, setDragOffset] = useState({ x: 0, y: 0 });

  if (!isOpen) return null;

  const handleMouseDown = (e) => {
    setIsDragging(true);
    setDragOffset({
      x: e.clientX - position.x,
      y: e.clientY - position.y,
    });
  };

  const handleMouseMove = (e) => {
    if (!isDragging) return;
    setPosition({
      x: e.clientX - dragOffset.x,
      y: e.clientY - dragOffset.y,
    });
  };

  const handleMouseUp = () => {
    setIsDragging(false);
  };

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
      <div
        className="modal-content modern-card draggable-modal"
        style={{
          transform: `translate(${position.x}px, ${position.y}px)`,
          cursor: isDragging ? 'grabbing' : 'default',
        }}
        onClick={(e) => e.stopPropagation()}
      >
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

          <button disabled={pending} type="submit" className="login-submit-btn">
            {pending ? `${t('login.submitBtn')}…` : t('login.submitBtn')}
          </button>
        </form>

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
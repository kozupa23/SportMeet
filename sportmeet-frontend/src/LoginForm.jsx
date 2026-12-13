import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import './LoginForm.css'; // Vlastní CSS pro přihlášení

export default function LoginForm({ isOpen, onClose, onLoginSuccess }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [loginData, setLoginData] = useState({ email: '', password: '' });
  const [pending, setPending] = useState(false);
  const [loginError, setLoginError] = useState('');

  // Stavy pro posouvání okna myší
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragOffset, setDragOffset] = useState({ x: 0, y: 0 });

  if (!isOpen) return null; // Pokud není okno otevřené, nic se nevykreslí

  const handleMouseDown = (e) => {
    setIsDragging(true);
    setDragOffset({
      x: e.clientX - position.x,
      y: e.clientY - position.y
    });
  };

  const handleMouseMove = (e) => {
    if (!isDragging) return;
    setPosition({
      x: e.clientX - dragOffset.x,
      y: e.clientY - dragOffset.y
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
      // Volá funkci pro přihlášení předanou z Dashboardu
      await onLoginSuccess(loginData.email.trim(), loginData.password);
      setLoginData({ email: '', password: '' });
    } catch (err) {
      setLoginError(err.message);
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
          cursor: isDragging ? 'grabbing' : 'default'
        }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Horní lišta pro chycení a tažení myší */}
        <div 
          onMouseDown={handleMouseDown}
          style={{ 
            display: 'flex', 
            justifyContent: 'space-between', 
            alignItems: 'center', 
            marginBottom: '20px',
            cursor: 'grab',
            paddingBottom: '8px',
            borderBottom: '1px solid var(--border-color)'
          }}
          title="Chyťte a táhněte pro přesun okna"
        >
          <h3 style={{ margin: 0, color: 'var(--text-main)' }}>{t('login.title')} ✥</h3>
          <button 
            onClick={onClose} 
            style={{ background: 'transparent', border: 'none', color: 'var(--text-muted)', fontSize: '1.25rem', cursor: 'pointer' }}
          >
            ✕
          </button>
        </div>

        {loginError && (
          <div className="dashboard-error-banner" role="alert" style={{ marginBottom: '16px' }}>
            <span>⚠️</span> {loginError}
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <div className="form-group" style={{ marginBottom: '16px', display: 'flex', flexDirection: 'column' }}>
            <label style={{ fontSize: '0.9rem', fontWeight: 600, color: 'var(--text-main)', marginBottom: '8px' }}>
              {t('login.emailLabel')} *
            </label>
            <input
              type="text"
              placeholder={t('login.emailPlaceholder')}
              value={loginData.email}
              onChange={(e) => setLoginData({ ...loginData, email: e.target.value })}
              required
              style={{ padding: '12px 16px', backgroundColor: 'var(--bg-app)', border: '1px solid var(--border-color)', borderRadius: '12px', color: 'var(--text-main)', width: '100%' }}
            />
          </div>

          <div className="form-group" style={{ marginBottom: '20px', display: 'flex', flexDirection: 'column' }}>
            <label style={{ fontSize: '0.9rem', fontWeight: 600, color: 'var(--text-main)', marginBottom: '8px' }}>
              {t('login.passwordLabel')} *
            </label>
            <input
              type="password"
              placeholder={t('common.passwordPlaceholder')}
              value={loginData.password}
              onChange={(e) => setLoginData({ ...loginData, password: e.target.value })}
              required
              style={{ padding: '12px 16px', backgroundColor: 'var(--bg-app)', border: '1px solid var(--border-color)', borderRadius: '12px', color: 'var(--text-main)', width: '100%' }}
            />
          </div>

          <button disabled={pending} type="submit" className="primary-action-btn" style={{ width: '100%' }}>
            {t('login.submitBtn')}
          </button>
        </form>

        {/* Přechod na registraci */}
        <div className="login-register-link">
          <span>Nemáte účet?</span>
          <button type="button" onClick={handleGoToRegister}>
            Přejít na registraci
          </button>
        </div>
      </div>
    </div>
  );
}
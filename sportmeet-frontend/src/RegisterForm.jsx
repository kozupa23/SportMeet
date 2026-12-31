import { validateRegistration } from './api/validation';
import { registerUser } from './api/users';
import { currentUser, logout, login } from './api/auth';
import { useNavigate } from 'react-router-dom';
import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import LoginForm from './LoginForm';
import Navbar from './Navbar';
import './RegisterForm.css';

export default function RegisterForm() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [user, setUser] = useState(null);
  const [error, setError] = useState('');
  const [pending, setPending] = useState(false);
  const [touched, setTouched] = useState({});
  const [showPassword, setShowPassword] = useState(false);
  const [isLoginOpen, setIsLoginOpen] = useState(false);
  const [isRegistered, setIsRegistered] = useState(false);

  const [formData, setFormData] = useState({
    login: '',
    display_name: '',
    email: '',
    password: '',
    confirmPassword: '',
  });

  useEffect(() => {
    let active = true;
    currentUser()
      .then((loggedUser) => {
        if (active) setUser(loggedUser);
      })
      .catch((err) => {
        console.error('Failed to fetch current user:', err);
        if (active) setError(err?.message || 'Failed to fetch current user.');
      });
    return () => {
      active = false;
    };
  }, []);

  async function handleLogout() {
    try {
      await logout();
      setUser(null);
      setError('');
    } catch (err) {
      console.error('Logout failed:', err);
      setError(err?.message || 'Failed to sign out.');
    }
  }

  const fieldErrors = validateRegistration(formData);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;
    setError('');
    setTouched(Object.fromEntries(Object.keys(formData).map((key) => [key, true])));
    if (Object.keys(fieldErrors).length) return;
    setPending(true);
    try {
      await registerUser({ ...formData, fullName: formData.display_name });
      setIsRegistered(true);
    } catch (err) {
      console.error('Registration failed:', err);
      setError(err?.message || 'Failed to register user.');
    } finally {
      setPending(false);
    }
  };

  const handleLoginSuccess = async (email, password) => {
    await login(email, password);
    const loggedUser = await currentUser();
    setUser(loggedUser);
    setError('');
    setIsLoginOpen(false);
    navigate('/');
  };

  return (
    <div className="dashboard-layout registration-layout" data-testid="register-container">
      <Navbar
        user={user}
        error={error}
        handleLogout={handleLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
      />

      <main className="dashboard-main register-main-content">
        <div className="register-card">
          {isRegistered ? (
            <div className="success-screen">
              <div className="success-icon" aria-hidden="true">
                ✓
              </div>

              <h2>{t('register.successTitle')}</h2>
              <p className="subtitle success-subtitle">
                {t('register.successSubtitleLine1')}
                <br />
                {t('register.successSubtitleLine2')}
              </p>

              <button
                type="button"
                className="submit-btn"
                onClick={() => setIsLoginOpen(true)}
              >
                {t('register.goToLogin')}
              </button>

              <p className="success-note">
                {t('register.successNote')}
              </p>

              <div className="success-close-wrap">
                <button
                  type="button"
                  className="success-close-btn"
                  onClick={() => navigate('/')}
                >
                  {t('common.closeModal')}
                </button>
              </div>
            </div>
          ) : (
            <>
              <span className="auth-eyebrow">{t('register.brandName')}</span>
              <h2>{t('register.title')}</h2>
              <p className="subtitle">{t('register.subtitle')}</p>

              <p role="alert">{error}</p>
              <form noValidate onSubmit={handleSubmit} data-testid="register-form">
                <div className="form-group">
                  <label htmlFor="login">{t('register.loginLabel')} *</label>
                  <input
                    id="login"
                    type="text"
                    name="login"
                    placeholder={t('register.loginPlaceholder')}
                    value={formData.login}
                    onBlur={() => setTouched((previous) => ({ ...previous, login: true }))}
                    aria-invalid={Boolean(touched.login && fieldErrors.login)}
                    aria-describedby="login-error"
                    onChange={handleChange}
                    data-testid="input-login"
                    required
                  />
                  {touched.login && fieldErrors.login && (
                    <small className="field-error" id="login-error" role="alert">
                      {t(fieldErrors.login)}
                    </small>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="display_name">{t('register.displayNameLabel')} *</label>
                  <input
                    id="display_name"
                    type="text"
                    name="display_name"
                    placeholder={t('register.displayNamePlaceholder')}
                    value={formData.display_name}
                    onBlur={() =>
                      setTouched((previous) => ({ ...previous, display_name: true }))
                    }
                    aria-invalid={Boolean(touched.display_name && fieldErrors.display_name)}
                    aria-describedby="display_name-error"
                    onChange={handleChange}
                    data-testid="input-display-name"
                    required
                  />
                  {touched.display_name && fieldErrors.display_name && (
                    <small className="field-error" id="display_name-error" role="alert">
                      {t(fieldErrors.display_name)}
                    </small>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="email">{t('register.emailLabel')} *</label>
                  <input
                    id="email"
                    type="email"
                    name="email"
                    placeholder={t('register.emailPlaceholder')}
                    value={formData.email}
                    onBlur={() => setTouched((previous) => ({ ...previous, email: true }))}
                    aria-invalid={Boolean(touched.email && fieldErrors.email)}
                    aria-describedby="email-error"
                    onChange={handleChange}
                    data-testid="input-email"
                    required
                  />
                  {touched.email && fieldErrors.email && (
                    <small className="field-error" id="email-error" role="alert">
                      {t(fieldErrors.email)}
                    </small>
                  )}
                </div>

                <div className="form-row">
                  <div className="form-group">
                    <label htmlFor="password">{t('register.passwordLabel')} *</label>
                    <input
                      id="password"
                      type={showPassword ? 'text' : 'password'}
                      name="password"
                      placeholder={t('common.passwordPlaceholder')}
                      value={formData.password}
                      onBlur={() =>
                        setTouched((previous) => ({ ...previous, password: true }))
                      }
                      aria-invalid={Boolean(touched.password && fieldErrors.password)}
                      aria-describedby="password-error"
                      onChange={handleChange}
                      data-testid="input-password"
                      required
                    />
                    {touched.password && fieldErrors.password && (
                      <small className="field-error" id="password-error" role="alert">
                        {t(fieldErrors.password)}
                      </small>
                    )}
                  </div>

                  <div className="form-group">
                    <label htmlFor="confirmPassword">
                      {t('register.confirmPasswordLabel')} *
                    </label>
                    <input
                      id="confirmPassword"
                      type={showPassword ? 'text' : 'password'}
                      name="confirmPassword"
                      placeholder={t('common.passwordPlaceholder')}
                      value={formData.confirmPassword}
                      onBlur={() =>
                        setTouched((previous) => ({ ...previous, confirmPassword: true }))
                      }
                      aria-invalid={Boolean(
                        touched.confirmPassword && fieldErrors.confirmPassword
                      )}
                      aria-describedby="confirmPassword-error"
                      onChange={handleChange}
                      data-testid="input-confirm-password"
                      required
                    />
                    {touched.confirmPassword && fieldErrors.confirmPassword && (
                      <small
                        className="field-error"
                        id="confirmPassword-error"
                        role="alert"
                      >
                        {t(fieldErrors.confirmPassword)}
                      </small>
                    )}
                  </div>
                </div>

                <p className="password-help">{t('register.passwordHelp')}</p>

                <label className="checkbox-row">
                  <input
                    type="checkbox"
                    checked={showPassword}
                    onChange={(e) => setShowPassword(e.target.checked)}
                  />
                  <span>{t('register.showPasswords')}</span>
                </label>

                <button
                  disabled={pending}
                  type="submit"
                  className="submit-btn"
                  data-testid="submit-btn"
                >
                  {pending ? `${t('register.submitBtn')}…` : t('register.submitBtn')}
                </button>
              </form>

              <div className="login-link">
                <span>{t('register.hasUser')}</span>
                <button
                  type="button"
                  onClick={() => setIsLoginOpen(true)}
                  data-testid="link-login"
                >
                  {t('register.loginLink')}
                </button>
              </div>
            </>
          )}
        </div>
      </main>

      <LoginForm
        isOpen={isLoginOpen}
        onClose={() => setIsLoginOpen(false)}
        onLoginSuccess={handleLoginSuccess}
      />
    </div>
  );
}
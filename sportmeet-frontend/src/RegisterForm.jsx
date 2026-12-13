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

  // Nový stav pro zobrazení úspěšného okna z obrázku
  const [isRegistered, setIsRegistered] = useState(false);

  const [formData, setFormData] = useState({
    login: '',
    display_name: '',
    email: '',
    password: '',
    confirmPassword: ''
  });

  useEffect(() => {
    let active = true;
    currentUser()
      .then((loggedUser) => {
        if (active) setUser(loggedUser);
      })
      .catch((err) => {
        if (active) setError(err.message);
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
      setError(err.message);
    }
  }

  const fieldErrors = validateRegistration(formData);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData({ ...formData, [name]: value });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;
    setError('');
    setTouched(Object.fromEntries(Object.keys(formData).map(key => [key, true])));
    if (Object.keys(fieldErrors).length) return;
    setPending(true);
    try {
      await registerUser({ ...formData, fullName: formData.display_name });
      // Po úspěšném uložení do DB přepneme stav na zobrazení potvrzovacího okna
      setIsRegistered(true);
    } catch (error) {
      setError(error.message);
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
      {/* Horní lišta */}
      <Navbar
        user={user}
        error={error}
        handleLogout={handleLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
      />

      {/* Formulářová stránka */}
      <main className="dashboard-main register-main-content">
        <div className="register-card">

          {/* PODMÍNKA: Pokud je účet vytvořen, zobrazí se design z obrázku */}
          {isRegistered ? (
            <div className="success-screen" style={{ textAlign: 'center', padding: '10px 0' }}>
              {/* Ikona / fajfka */}
              <div style={{
                width: '56px',
                height: '56px',
                backgroundColor: '#E8F5E9',
                color: '#2D6A4F',
                borderRadius: '50%',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                fontSize: '24px',
                margin: '0 auto 20px auto',
                fontWeight: 'bold'
              }}>
                ✓
              </div>

              <h2>Účet byl vytvořen</h2>
              <p className="subtitle" style={{ marginBottom: '28px', lineHeight: '1.5' }}>
                Registrace proběhula úspěšně.<br />
                Nyní se můžete přihlásit do SportMeet.
              </p>

              {/* Tlačítko pro přechod na přihlášení (otevře modální okno) */}
              <button
                type="button"
                className="submit-btn"
                onClick={() => setIsLoginOpen(true)}
                style={{ marginBottom: '20px' }}
              >
                Přejít na přihlášení
              </button>

              <p style={{ fontSize: '0.85rem', color: '#64748B', margin: 0 }}>
                Registrace sama o sobě nezakládá členství ve skupině.
              </p>

              {/* Tlačítko pro zavření / návrat zpět */}
              <div style={{ marginTop: '20px' }}>
                <button
                  type="button"
                  onClick={() => navigate('/')}
                  style={{ background: 'none', border: 'none', color: '#64748B', cursor: 'pointer', fontSize: '0.9rem', textDecoration: 'underline' }}
                >
                  Zavřít okno
                </button>
              </div>
            </div>
          ) : (
            /* JINAK se zobrazí klasický registrační formulář */
            <>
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
                    onBlur={() => setTouched(previous => ({ ...previous, login: true }))}
                    aria-invalid={Boolean(touched.login && fieldErrors.login)}
                    aria-describedby="login-error"
                    onChange={handleChange}
                    data-testid="input-login"
                    required
                  />
                  {touched.login && fieldErrors.login &&
                    <small className="field-error" id="login-error" role="alert">{fieldErrors.login}</small>}
                </div>

                <div className="form-group">
                  <label htmlFor="display_name">{t('register.displayNameLabel')} *</label>
                  <input
                    id="display_name"
                    type="text"
                    name="display_name"
                    placeholder={t('register.displayNamePlaceholder')}
                    value={formData.display_name}
                    onBlur={() => setTouched(previous => ({ ...previous, display_name: true }))}
                    aria-invalid={Boolean(touched.display_name && fieldErrors.display_name)}
                    aria-describedby="display_name-error"
                    onChange={handleChange}
                    data-testid="input-display-name"
                    required
                  />
                  {touched.display_name && fieldErrors.display_name &&
                    <small className="field-error" id="display_name-error" role="alert">{fieldErrors.display_name}</small>}
                </div>

                <div className="form-group">
                  <label htmlFor="email">{t('register.emailLabel')} *</label>
                  <input
                    id="email"
                    type="email"
                    name="email"
                    placeholder={t('register.emailPlaceholder')}
                    value={formData.email}
                    onBlur={() => setTouched(previous => ({ ...previous, email: true }))}
                    aria-invalid={Boolean(touched.email && fieldErrors.email)}
                    aria-describedby="email-error"
                    onChange={handleChange}
                    data-testid="input-email"
                    required
                  />
                  {touched.email && fieldErrors.email &&
                    <small className="field-error" id="email-error" role="alert">{fieldErrors.email}</small>}
                </div>

                <div className="form-row">
                  <div className="form-group">
                    <label htmlFor="password">{t('register.passwordLabel')} *</label>
                    <input
                      id="password"
                      type={showPassword ? "text" : "password"}
                      name="password"
                      placeholder={t('common.passwordPlaceholder')}
                      value={formData.password}
                      onBlur={() => setTouched(previous => ({ ...previous, password: true }))}
                      aria-invalid={Boolean(touched.password && fieldErrors.password)}
                      aria-describedby="password-error"
                      onChange={handleChange}
                      data-testid="input-password"
                      required
                    />
                    {touched.password && fieldErrors.password &&
                      <small className="field-error" id="password-error" role="alert">{fieldErrors.password}</small>}
                  </div>

                  <div className="form-group">
                    <label htmlFor="confirmPassword">{t('register.confirmPasswordLabel')} *</label>
                    <input
                      id="confirmPassword"
                      type={showPassword ? "text" : "password"}
                      name="confirmPassword"
                      placeholder={t('common.passwordPlaceholder')}
                      value={formData.confirmPassword}
                      onBlur={() => setTouched(previous => ({ ...previous, confirmPassword: true }))}
                      aria-invalid={Boolean(touched.confirmPassword && fieldErrors.confirmPassword)}
                      aria-describedby="confirmPassword-error"
                      onChange={handleChange}
                      data-testid="input-confirm-password"
                      required
                    />
                    {touched.confirmPassword && fieldErrors.confirmPassword &&
                      <small className="field-error" id="confirmPassword-error" role="alert">{fieldErrors.confirmPassword}</small>}
                  </div>
                </div>

                <p className="password-help">{t('register.passwordHelp')}</p>
                <label>
                  <input
                    type="checkbox"
                    checked={showPassword}
                    onChange={e => setShowPassword(e.target.checked)}
                  />
                  {t('register.showPasswords')}
                </label>

                <button disabled={pending} type="submit" className="submit-btn" data-testid="submit-btn">
                  {t('register.submitBtn')}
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

      {/* Přihlašovací modální okno */}
      <LoginForm
        isOpen={isLoginOpen}
        onClose={() => setIsLoginOpen(false)}
        onLoginSuccess={handleLoginSuccess}
      />
    </div>
  );
}
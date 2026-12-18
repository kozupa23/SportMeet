import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { currentUser, logout, login } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import './CreateGroupForm.css';

const MAX_NAME_LENGTH = 100;

// Získává CSRF hlavičku ze serveru a ověřuje její platnost
async function getCsrfHeaders() {
  const csrfResponse = await fetch('/api/v1/auth/csrf', {
    credentials: 'include',
  });

  if (!csrfResponse.ok) {
    throw new Error('Failed to fetch CSRF token.');
  }

  const { headerName, token } = await csrfResponse.json();
  if (!headerName || !token) {
    throw new Error('Server returned an invalid CSRF token.');
  }

  return { [headerName]: token };
}

// Normalizuje vstupy (ořezání názvu a převod prázdného popisu na null) a vytváří skupinu
async function createGroup({ name, description, visibility }) {
  const trimmedName = name.trim();
  const trimmedDescription = description?.trim() ? description.trim() : null;
  const csrfHeaders = await getCsrfHeaders();

  const response = await fetch('/api/v1/groups', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...csrfHeaders,
    },
    credentials: 'include',
    body: JSON.stringify({
      name: trimmedName,
      description: trimmedDescription,
      visibility,
    }),
  });

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    const message =
      data?.detail ||
      data?.message ||
      data?.error ||
      `Failed to create group (HTTP ${response.status}).`;
    throw new Error(message);
  }

  return data;
}

// Validuje povinný název (po ořezání), jeho maximální délku a povolenou viditelnost
function validateGroupForm(formData, t) {
  const errors = {};
  const trimmedName = formData.name.trim();

  if (!trimmedName) {
    errors.name = t('group.create.nameRequired');
  } else if (trimmedName.length > MAX_NAME_LENGTH) {
    errors.name = t('group.create.nameMaxLength', { max: MAX_NAME_LENGTH });
  }

  if (!['PUBLIC', 'PRIVATE'].includes(formData.visibility)) {
    errors.visibility = t('group.create.visibilityInvalid');
  }

  return errors;
}

export default function CreateGroupForm({
  user: initialUser = null,
  error: navbarError = null,
  handleLogout,
  onGroupCreated,
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();

  const [user, setUser] = useState(initialUser);
  const [authError, setAuthError] = useState(navbarError || '');

  // Ověřuje aktuálního přihlášeného uživatele po načtení komponenty
  useEffect(() => {
    let active = true;
    currentUser()
      .then((loggedUser) => {
        if (active) setUser(loggedUser);
      })
      .catch((err) => {
        console.error('Failed to fetch current user:', err);
        if (active) setAuthError(err?.message || '');
      });
    return () => {
      active = false;
    };
  }, []);

  // Odhlašuje uživatele a čistí uživatelský stav i případnou chybu přihlášení
  async function handleGroupLogout() {
    try {
      await logout();
      setUser(null);
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      console.error('Failed to sign out:', err);
      setAuthError(err?.message || 'Failed to sign out.');
    }
  }

  const [formData, setFormData] = useState({
    name: '',
    description: '',
    visibility: 'PUBLIC',
  });
  const [touched, setTouched] = useState({});
  const [pending, setPending] = useState(false);
  const [submitError, setSubmitError] = useState('');
  const [createdGroup, setCreatedGroup] = useState(null);
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  const fieldErrors = validateGroupForm(formData, t);

  // Aktualizuje hodnotu pole a maže předchozí chybu odeslání
  const handleChange = (e) => {
    const { name, value } = e.target;
    setSubmitError('');
    setFormData((prev) => ({ ...prev, [name]: value }));
  };

  // Označuje pole jako navštívené pro zobrazení validační chyby
  const handleBlur = (e) => {
    const { name } = e.target;
    setTouched((prev) => ({ ...prev, [name]: true }));
  };

  // Brání duplicitnímu odeslání, ověřuje přihlášení a validaci a vytváří skupinu
  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;

    setSubmitError('');
    setTouched({ name: true, description: true, visibility: true });

    if (!user) {
      setSubmitError(t('group.create.loginRequiredSubmit'));
      return;
    }

    if (Object.keys(fieldErrors).length > 0) {
      return;
    }

    setPending(true);
    try {
      const result = await createGroup(formData);
      setCreatedGroup(
        result ?? {
          name: formData.name.trim(),
          visibility: formData.visibility,
        }
      );

      if (typeof onGroupCreated === 'function') {
        onGroupCreated(result);
      }
    } catch (err) {
      console.error('Failed to create group:', err);
      setSubmitError(err?.message || t('common.unexpectedError'));
    } finally {
      setPending(false);
    }
  };

  // Naviguje na detail nově vytvořené skupiny nebo na obecnou cestu detailu
  const handleGoToDetail = () => {
    const groupId = createdGroup?.id ?? createdGroup?.groupId;
    if (groupId) {
      navigate(`/groups/${groupId}`);
    } else {
      navigate('/groups/detail');
    }
  };

  return (
    <div className="dashboard-layout registration-layout" data-testid="create-group-container">
      <Navbar
        user={user}
        error={authError}
        handleLogout={handleGroupLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
      />

      <main className="dashboard-main register-main-content">
        <div className="register-card">
          {createdGroup ? (
            <div className="group-success-screen" data-testid="group-created-confirmation">
              <div className="group-success-icon" aria-hidden="true">✓</div>
              <h2>{t('group.create.successTitle')}</h2>
              <p className="subtitle">
                {t('group.create.successDescPrefix')}{' '}
                <strong>{createdGroup.name || formData.name.trim()}</strong>{' '}
                {t('group.create.successDescSuffix')}
              </p>

              <button
                type="button"
                className="submit-btn"
                onClick={handleGoToDetail}
                data-testid="go-to-group-detail-btn"
              >
                {t('group.create.goToDetail')}
              </button>

              <div className="group-success-secondary-actions">
                <button
                  type="button"
                  className="group-secondary-link-btn"
                  onClick={() => {
                    setCreatedGroup(null);
                    setTouched({});
                    setFormData({ name: '', description: '', visibility: 'PUBLIC' });
                  }}
                >
                  {t('group.create.createAnother')}
                </button>
              </div>
            </div>
          ) : (
            <>
              <span className="auth-eyebrow">{t('group.create.eyebrow')}</span>
              <h2>{t('group.create.title')}</h2>
              <p className="subtitle">{t('group.create.subtitle')}</p>

              {!user && (
                <div className="group-auth-notice" role="status">
                  <span>{t('group.create.loginRequiredNotice')}</span>
                  <button
                    type="button"
                    className="group-inline-link-btn"
                    onClick={() => setIsLoginOpen(true)}
                  >
                    {t('common.signIn')}
                  </button>
                </div>
              )}

              <p role="alert">{submitError}</p>

              <form noValidate onSubmit={handleSubmit} data-testid="create-group-form">
                <div className="form-group">
                  <label htmlFor="group-name">{t('group.create.nameLabel')}</label>
                  <input
                    id="group-name"
                    type="text"
                    name="name"
                    maxLength={MAX_NAME_LENGTH}
                    placeholder={t('group.create.namePlaceholder')}
                    value={formData.name}
                    onBlur={handleBlur}
                    onChange={handleChange}
                    aria-invalid={Boolean(touched.name && fieldErrors.name)}
                    aria-describedby="group-name-error"
                    data-testid="input-group-name"
                    required
                  />
                  {touched.name && fieldErrors.name && (
                    <small className="field-error" id="group-name-error" role="alert">
                      {fieldErrors.name}
                    </small>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="group-description">{t('group.create.descriptionLabel')}</label>
                  <textarea
                    id="group-description"
                    name="description"
                    rows={4}
                    placeholder={t('group.create.descriptionPlaceholder')}
                    value={formData.description}
                    onBlur={handleBlur}
                    onChange={handleChange}
                    aria-describedby="group-description-help"
                    data-testid="input-group-description"
                  />
                  <small className="group-field-help" id="group-description-help">
                    {t('group.create.descriptionHelp')}
                  </small>
                </div>

                <div className="form-group">
                  <span className="group-fieldset-label">{t('group.create.visibilityLabel')}</span>

                  <div
                    className="group-visibility-options"
                    role="radiogroup"
                    aria-label={t('group.create.visibilityLabel')}
                  >
                    <label
                      className={`group-visibility-option ${
                        formData.visibility === 'PUBLIC' ? 'selected' : ''
                      }`}
                    >
                      <input
                        type="radio"
                        name="visibility"
                        value="PUBLIC"
                        checked={formData.visibility === 'PUBLIC'}
                        onBlur={handleBlur}
                        onChange={handleChange}
                        data-testid="radio-visibility-public"
                      />
                      <span className="group-visibility-content">
                        <strong>{t('group.create.visibilityPublicTitle')}</strong>
                        <small>{t('group.create.visibilityPublicDesc')}</small>
                      </span>
                    </label>

                    <label
                      className={`group-visibility-option ${
                        formData.visibility === 'PRIVATE' ? 'selected' : ''
                      }`}
                    >
                      <input
                        type="radio"
                        name="visibility"
                        value="PRIVATE"
                        checked={formData.visibility === 'PRIVATE'}
                        onBlur={handleBlur}
                        onChange={handleChange}
                        data-testid="radio-visibility-private"
                      />
                      <span className="group-visibility-content">
                        <strong>{t('group.create.visibilityPrivateTitle')}</strong>
                        <small>{t('group.create.visibilityPrivateDesc')}</small>
                      </span>
                    </label>
                  </div>

                  {touched.visibility && fieldErrors.visibility && (
                    <small className="field-error" role="alert">
                      {fieldErrors.visibility}
                    </small>
                  )}
                </div>

                <button
                  type="submit"
                  className="submit-btn"
                  disabled={pending || !user}
                  data-testid="submit-create-group-btn"
                >
                  {pending ? t('group.create.submitting') : t('group.create.submit')}
                </button>
              </form>

              <div className="login-link">
                <button
                  type="button"
                  onClick={() => navigate('/')}
                  data-testid="cancel-create-group-btn"
                >
                  {t('common.backToDashboard')}
                </button>
              </div>
            </>
          )}
        </div>
      </main>

      <LoginForm
        isOpen={isLoginOpen}
        onClose={() => setIsLoginOpen(false)}
        onLoginSuccess={async (email, password) => {
          await login(email, password);
          const loggedUser = await currentUser();
          setUser(loggedUser);
          setAuthError('');
          setSubmitError('');
          setIsLoginOpen(false);
        }}
      />
    </div>
  );
}
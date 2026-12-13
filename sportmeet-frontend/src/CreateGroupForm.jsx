import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { currentUser, logout, login } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import './CreateGroupForm.css';

const MAX_NAME_LENGTH = 100;

async function getCsrfHeaders() {
  const csrfResponse = await fetch('/api/v1/auth/csrf', {
    credentials: 'include',
  });

  if (!csrfResponse.ok) {
    throw new Error('Nepodařilo se načíst CSRF token.');
  }

  const { headerName, token } = await csrfResponse.json();
  if (!headerName || !token) {
    throw new Error('Server vrátil neplatný CSRF token.');
  }

  return { [headerName]: token };
}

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
      'Skupinu se nepodařilo vytvořit. Zkontrolujte zadané údaje nebo zkuste akci později.';
    throw new Error(message);
  }

  return data;
}

function validateGroupForm(formData) {
  const errors = {};
  const trimmedName = formData.name.trim();

  if (!trimmedName) {
    errors.name = 'Název skupiny je povinný a nesmí být prázdný.';
  } else if (trimmedName.length > MAX_NAME_LENGTH) {
    errors.name = `Název skupiny může mít maximálně ${MAX_NAME_LENGTH} znaků.`;
  }

  if (!['PUBLIC', 'PRIVATE'].includes(formData.visibility)) {
    errors.visibility = 'Vyberte platnou viditelnost skupiny (PUBLIC nebo PRIVATE).';
  }

  return errors;
}

export default function CreateGroupForm({
  user: initialUser = null,
  error: navbarError = null,
  handleLogout,
  onGroupCreated,
}) {
  const navigate = useNavigate();

  // 1. PRVNÍ KÓD: načtení přihlášeného uživatele a odhlášení na této stránce
  const [user, setUser] = useState(initialUser);
  const [authError, setAuthError] = useState(navbarError || '');

  useEffect(() => {
    let active = true;
    currentUser()
      .then((loggedUser) => {
        if (active) setUser(loggedUser);
      })
      .catch((err) => {
        if (active) setAuthError(err?.message || '');
      });
    return () => {
      active = false;
    };
  }, []);

  async function handleGroupLogout() {
    try {
      await logout();
      setUser(null);
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      setAuthError(err?.message || 'Odhlášení se nepodařilo.');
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

  const fieldErrors = validateGroupForm(formData);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setSubmitError('');
    setFormData((prev) => ({ ...prev, [name]: value }));
  };

  const handleBlur = (e) => {
    const { name } = e.target;
    setTouched((prev) => ({ ...prev, [name]: true }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;

    setSubmitError('');
    setTouched({ name: true, description: true, visibility: true });

    if (!user) {
      setSubmitError('Pro založení sportovní skupiny musíte být přihlášeni.');
      return;
    }

    if (Object.keys(fieldErrors).length > 0) {
      return;
    }

    setPending(true);
    try {
      const result = await createGroup(formData);
      setCreatedGroup(result ?? {
        name: formData.name.trim(),
        visibility: formData.visibility,
      });

      if (typeof onGroupCreated === 'function') {
        onGroupCreated(result);
      }
    } catch (err) {
      setSubmitError(
        err?.message || 'Při vytváření skupiny došlo k neočekávané chybě.'
      );
    } finally {
      setPending(false);
    }
  };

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
              <h2>Skupina byla založena</h2>
              <p className="subtitle">
                Sportovní skupina <strong>{createdGroup.name || formData.name.trim()}</strong> je nyní
                aktivní a jste jejím hlavním vlastníkem (OWNER).
              </p>

              <button
                type="button"
                className="submit-btn"
                onClick={handleGoToDetail}
                data-testid="go-to-group-detail-btn"
              >
                Přejít na detail skupiny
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
                  Založit další skupinu
                </button>
              </div>
            </div>
          ) : (
            <>
              <h2>Založit sportovní skupinu</h2>
              <p className="subtitle">
                Vyplňte základní údaje nové skupiny. Po vytvoření se automaticky stanete jejím správcem.
              </p>

              {!user && (
                <div className="group-auth-notice" role="status">
                  <span>Pro založení skupiny je nutné přihlášení.</span>
                  <button
                    type="button"
                    className="group-inline-link-btn"
                    onClick={() => setIsLoginOpen(true)}
                  >
                    Přihlásit se
                  </button>
                </div>
              )}

              <p role="alert">{submitError}</p>

              <form noValidate onSubmit={handleSubmit} data-testid="create-group-form">
                <div className="form-group">
                  <label htmlFor="group-name">Název skupiny *</label>
                  <input
                    id="group-name"
                    type="text"
                    name="name"
                    maxLength={MAX_NAME_LENGTH}
                    placeholder="Např. Úterní běhání v parku"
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
                  <label htmlFor="group-description">Popis skupiny (nepovinné)</label>
                  <textarea
                    id="group-description"
                    name="description"
                    rows={4}
                    placeholder="Krátký popis zaměření skupiny, úrovně nebo místa setkávání..."
                    value={formData.description}
                    onBlur={handleBlur}
                    onChange={handleChange}
                    aria-describedby="group-description-help"
                    data-testid="input-group-description"
                  />
                  <small className="group-field-help" id="group-description-help">
                    Nepovinný údaj – můžete ho kdykoliv doplnit nebo upravit později.
                  </small>
                </div>

                <div className="form-group">
                  <span className="group-fieldset-label">Viditelnost skupiny *</span>

                  <div className="group-visibility-options" role="radiogroup" aria-label="Viditelnost skupiny">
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
                        <strong>PUBLIC (Veřejná)</strong>
                        <small>
                          Skupina a její základní informace jsou viditelné v přehledu skupin.
                        </small>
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
                        <strong>PRIVATE (Soukromá)</strong>
                        <small>
                          Skupina není automaticky zpřístupněna neoprávněným uživatelům.
                        </small>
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
                  {pending ? 'Vytvářím skupinu...' : 'Založit skupinu'}
                </button>
              </form>

              <div className="login-link">
                <button
                  type="button"
                  onClick={() => navigate('/')}
                  data-testid="cancel-create-group-btn"
                >
                  Zpět na přehled
                </button>
              </div>
            </>
          )}
        </div>
      </main>

      {/* 2. DRUHÝ KÓD: aktualizace uživatele po přihlášení přes modální okno */}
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
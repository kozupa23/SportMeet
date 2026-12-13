import { useCallback, useState } from 'react';

function parseJsonSafely(rawText) {
  if (!rawText) return null;
  try {
    return JSON.parse(rawText);
  } catch {
    return null;
  }
}

function getCsrfTokenFallback() {
  if (typeof document === 'undefined') return null;

  const metaToken = document
    .querySelector('meta[name="_csrf"], meta[name="csrf-token"], meta[name="xsrf-token"]')
    ?.getAttribute('content');
  if (metaToken) return metaToken;

  const cookies = document.cookie ? document.cookie.split(';') : [];
  for (const cookie of cookies) {
    const [rawName, ...rest] = cookie.trim().split('=');
    if (rawName === 'XSRF-TOKEN' || rawName === 'CSRF-TOKEN') {
      return decodeURIComponent(rest.join('='));
    }
  }

  return null;
}

async function getCsrfHeaders() {
  try {
    const csrfResponse = await fetch('/api/v1/auth/csrf', {
      credentials: 'include',
    });

    if (csrfResponse.ok) {
      const { headerName, token } = await csrfResponse.json();
      if (headerName && token) {
        return { [headerName]: token };
      }
    }
  } catch {
    // Fallback na meta tag nebo cookie
  }

  const fallbackToken = getCsrfTokenFallback();
  return fallbackToken ? { 'X-XSRF-TOKEN': fallbackToken } : {};
}

async function postAddGroupMember(groupId, payload) {
  const csrfHeaders = await getCsrfHeaders();
  const response = await fetch(
    `/api/v1/groups/${encodeURIComponent(groupId)}/members`,
    {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        ...csrfHeaders,
      },
      body: JSON.stringify(payload),
    }
  );

  const rawText = await response.text().catch(() => '');
  const data = parseJsonSafely(rawText);

  if (!response.ok) {
    const serverMessage =
      data?.detail ||
      data?.message ||
      data?.error ||
      (rawText && rawText.length < 300 ? rawText : '');

    let friendlyMessage =
      serverMessage || `Přidání člena se nepodařilo. (HTTP ${response.status})`;

    if (response.status === 403) {
      friendlyMessage = 'Nemáte oprávnění přidávat členy do této skupiny.';
    } else if (response.status === 404) {
      friendlyMessage =
        serverMessage ||
        'Skupina neexistuje nebo uživatel se zadaným loginem neexistuje či není aktivní.';
    } else if (response.status === 409) {
      friendlyMessage =
        serverMessage ||
        'Uživatel už je aktivním členem skupiny nebo došlo ke souběžné změně skupiny.';
    }

    const error = new Error(friendlyMessage);
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

export default function AddMember({
  isOpen,
  groupId,
  groupName,
  existingMembers = [],
  onClose,
  onMemberAdded,
}) {
  const [loginInput, setLoginInput] = useState('');
  const [emailInput, setEmailInput] = useState('');
  const [pendingCandidate, setPendingCandidate] = useState(null);

  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState('');

  const resetState = useCallback(() => {
    setLoginInput('');
    setEmailInput('');
    setPendingCandidate(null);
    setFormError('');
    setSubmitting(false);
  }, []);

  const handleClose = useCallback(() => {
    if (submitting) return;
    resetState();
    if (typeof onClose === 'function') {
      onClose();
    }
  }, [submitting, resetState, onClose]);

  if (!isOpen) return null;

  const handlePrepareConfirmation = (event) => {
    event.preventDefault();
    if (submitting) return;

    setFormError('');
    const trimmedLogin = loginInput.trim();
    const trimmedEmail = emailInput.trim();

    if (!trimmedLogin) {
      setFormError('Zadejte uživatelské jméno (login) uživatele.');
      return;
    }

    if (!trimmedEmail) {
      setFormError('Zadejte e-mail uživatele.');
      return;
    }

    const alreadyMember = existingMembers.some(
      (m) => m?.login && String(m.login).trim().toLowerCase() === trimmedLogin.toLowerCase()
    );
    if (alreadyMember) {
      setFormError('Tento uživatel je již aktivním členem skupiny.');
      return;
    }

    setPendingCandidate({
      login: trimmedLogin,
      email: trimmedEmail,
    });
  };

  const handleConfirmAdd = async () => {
    if (!pendingCandidate || submitting) return;

    setFormError('');

    if (!groupId) {
      setFormError('Chybí identifikátor skupiny.');
      return;
    }

    setSubmitting(true);
    try {
      // Backend přidává člena podle loginu; e-mail neposíláme, aby nevznikl konflikt s neznámým polem DTO
      const updatedGroupDetail = await postAddGroupMember(groupId, {
        login: pendingCandidate.login,
      });

      const added = pendingCandidate;
      resetState();

      if (typeof onMemberAdded === 'function') {
        onMemberAdded(updatedGroupDetail, added);
      }

      if (typeof onClose === 'function') {
        onClose();
      }
    } catch (err) {
      setFormError(err?.message || 'Přidání člena se nepodařilo.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="modal-overlay group-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="add-member-modal-title"
      data-testid="add-member-modal"
    >
      <div className="group-modal-card">
        <div className="group-modal-header">
          <h3 id="add-member-modal-title">
            {pendingCandidate ? 'Potvrzení přidání člena' : 'Přidat člena'}
          </h3>
          <button
            type="button"
            className="group-modal-close"
            aria-label="Zavřít modální okno"
            onClick={handleClose}
            disabled={submitting}
          >
            ×
          </button>
        </div>

        {formError && (
          <div
            className="group-edit-alert error"
            role="alert"
            data-testid="add-member-error"
          >
            {formError}
          </div>
        )}

        {!pendingCandidate ? (
          <form onSubmit={handlePrepareConfirmation} noValidate>
            <p className="group-modal-subtitle">
              Zadejte údaje registrovaného uživatele s platným účtem pro skupinu{' '}
              <strong>{groupName}</strong>:
            </p>

            <div className="group-edit-field">
              <label htmlFor="add-member-login">Uživatelské jméno (login) *</label>
              <input
                id="add-member-login"
                type="text"
                value={loginInput}
                onChange={(e) => setLoginInput(e.target.value)}
                placeholder="např. jan.novak"
                disabled={submitting}
                data-testid="add-member-login-input"
              />
            </div>

            <div className="group-edit-field">
              <label htmlFor="add-member-email">E-mail *</label>
              <input
                id="add-member-email"
                type="email"
                value={emailInput}
                onChange={(e) => setEmailInput(e.target.value)}
                placeholder="např. jan.novak@domena.cz"
                disabled={submitting}
                data-testid="add-member-email-input"
              />
            </div>

            <div className="group-validity-modal-actions">
              <button
                type="button"
                className="secondary-action-btn"
                onClick={handleClose}
                disabled={submitting}
              >
                Zrušit
              </button>
              <button
                type="submit"
                className="primary-action-btn"
                disabled={submitting}
                data-testid="prepare-add-member-btn"
              >
                Pokračovat
              </button>
            </div>
          </form>
        ) : (
          <>
            <p className="group-modal-subtitle" data-testid="add-member-confirmation-text">
              Opravdu chcete přidat uživatele s loginem{' '}
              <strong>{pendingCandidate.login}</strong> (e-mail:{' '}
              <strong>{pendingCandidate.email}</strong>) do skupiny{' '}
              <strong>{groupName}</strong>? Po potvrzení získá roli{' '}
              <strong>MEMBER</strong>.
            </p>

            <div className="group-validity-modal-actions">
              <button
                type="button"
                className="secondary-action-btn"
                disabled={submitting}
                data-testid="cancel-add-member-btn"
                onClick={() => {
                  setFormError('');
                  setPendingCandidate(null);
                }}
              >
                Zpět
              </button>
              <button
                type="button"
                className="primary-action-btn"
                disabled={submitting}
                data-testid="confirm-add-member-btn"
                onClick={handleConfirmAdd}
              >
                {submitting ? 'Přidávám...' : 'Potvrdit přidání'}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';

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

// Získává CSRF hlavičku ze serveru se zálohou na meta tag nebo cookie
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
  } catch (err) {
    console.warn('CSRF endpoint fallback triggered:', err);
  }

  const fallbackToken = getCsrfTokenFallback();
  return fallbackToken ? { 'X-XSRF-TOKEN': fallbackToken } : {};
}

// Odesílá požadavek na přidání člena a mapuje klíčové chybové stavy (403, 404, 409)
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

    let errorMessage =
      serverMessage || `Failed to add group member (HTTP ${response.status}).`;

    if (response.status === 403) {
      errorMessage = 'You do not have permission to add members to this group.';
    } else if (response.status === 404) {
      errorMessage =
        serverMessage ||
        'Group does not exist or the user with the given login does not exist or is inactive.';
    } else if (response.status === 409) {
      errorMessage =
        serverMessage ||
        'User is already an active member of the group or a concurrent group update occurred.';
    }

    const error = new Error(errorMessage);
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
  const { t } = useTranslation();

  const [loginInput, setLoginInput] = useState('');
  const [emailInput, setEmailInput] = useState('');
  const [pendingCandidate, setPendingCandidate] = useState(null);

  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState('');

  // Vrací formulář, kandidáta i chybové a odesílací stavy do výchozího nastavení
  const resetState = useCallback(() => {
    setLoginInput('');
    setEmailInput('');
    setPendingCandidate(null);
    setFormError('');
    setSubmitting(false);
  }, []);

  // Zavře modální okno a resetuje stav, pokud právě neprobíhá odesílání
  const handleClose = useCallback(() => {
    if (submitting) return;
    resetState();
    if (typeof onClose === 'function') {
      onClose();
    }
  }, [submitting, resetState, onClose]);

  if (!isOpen) return null;

  // Ověřuje povinný login a e-mail, kontroluje duplicitní členství a připraví potvrzovací krok
  const handlePrepareConfirmation = (event) => {
    event.preventDefault();
    if (submitting) return;

    setFormError('');
    const trimmedLogin = loginInput.trim();
    const trimmedEmail = emailInput.trim();

    if (!trimmedLogin) {
      setFormError(t('group.addMember.loginRequired'));
      return;
    }

    if (!trimmedEmail) {
      setFormError(t('group.addMember.emailRequired'));
      return;
    }

    const alreadyMember = existingMembers.some(
      (m) => m?.login && String(m.login).trim().toLowerCase() === trimmedLogin.toLowerCase()
    );
    if (alreadyMember) {
      setFormError(t('group.addMember.alreadyMember'));
      return;
    }

    setPendingCandidate({
      login: trimmedLogin,
      email: trimmedEmail,
    });
  };

  // Po potvrzení odešle pouze login (bez e-mailu) na API, vyčistí stav a vyvolá callbacky
  const handleConfirmAdd = async () => {
    if (!pendingCandidate || submitting) return;

    setFormError('');

    if (!groupId) {
      setFormError(t('group.addMember.missingGroupId'));
      return;
    }

    setSubmitting(true);
    try {
      // Backend přidává člena podle loginu; e-mail se neposílá, aby nedocházelo ke konfliktům polí DTO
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
      console.error('Failed to add group member:', err);
      setFormError(err?.message || 'Failed to add group member.');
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
            {pendingCandidate ? t('group.addMember.confirmTitle') : t('group.addMember.title')}
          </h3>
          <button
            type="button"
            className="group-modal-close"
            aria-label={t('common.closeModal')}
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
              {t('group.addMember.subtitlePrefix')} <strong>{groupName}</strong>:
            </p>

            <div className="group-edit-field">
              <label htmlFor="add-member-login">{t('group.addMember.loginLabel')}</label>
              <input
                id="add-member-login"
                type="text"
                value={loginInput}
                onChange={(e) => setLoginInput(e.target.value)}
                placeholder={t('group.addMember.loginPlaceholder')}
                disabled={submitting}
                data-testid="add-member-login-input"
              />
            </div>

            <div className="group-edit-field">
              <label htmlFor="add-member-email">{t('group.addMember.emailLabel')}</label>
              <input
                id="add-member-email"
                type="email"
                value={emailInput}
                onChange={(e) => setEmailInput(e.target.value)}
                placeholder={t('group.addMember.emailPlaceholder')}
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
                {t('common.cancel')}
              </button>
              <button
                type="submit"
                className="primary-action-btn"
                disabled={submitting}
                data-testid="prepare-add-member-btn"
              >
                {t('group.addMember.continue')}
              </button>
            </div>
          </form>
        ) : (
          <>
            <p className="group-modal-subtitle" data-testid="add-member-confirmation-text">
              {t('group.addMember.confirmTextPrefix')} <strong>{pendingCandidate.login}</strong> (
              {t('group.addMember.confirmTextEmailLabel')} <strong>{pendingCandidate.email}</strong>){' '}
              {t('group.addMember.confirmTextGroupPreposition')} <strong>{groupName}</strong>
              {t('group.addMember.confirmTextSuffix')} <strong>MEMBER</strong>.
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
                {t('group.addMember.back')}
              </button>
              <button
                type="button"
                className="primary-action-btn"
                disabled={submitting}
                data-testid="confirm-add-member-btn"
                onClick={handleConfirmAdd}
              >
                {submitting ? t('group.addMember.submitting') : t('group.addMember.confirmAdd')}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
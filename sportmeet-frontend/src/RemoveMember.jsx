import { useCallback, useMemo, useState } from 'react';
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

// Odesílá požadavek na odebrání člena a mapuje chybové stavy (403, 404, 409)
async function deleteGroupMember(groupId, userId) {
  const csrfHeaders = await getCsrfHeaders();
  const response = await fetch(
    `/api/v1/groups/${encodeURIComponent(groupId)}/members/${encodeURIComponent(userId)}`,
    {
      method: 'DELETE',
      credentials: 'include',
      headers: {
        ...csrfHeaders,
      },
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
      serverMessage || `Failed to remove group member (HTTP ${response.status}).`;

    if (response.status === 403) {
      errorMessage =
        serverMessage || 'You do not have permission to remove members from this group.';
    } else if (response.status === 404) {
      errorMessage =
        serverMessage || 'Group or active membership was not found.';
    } else if (response.status === 409) {
      errorMessage =
        serverMessage ||
        'Membership is already ended, cannot be removed, or a concurrent update occurred.';
    }

    const error = new Error(errorMessage);
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

function getMemberUserId(member) {
  return member?.userId ?? member?.id ?? null;
}

function getMemberRole(member) {
  return member?.role ?? member?.membershipRole ?? null;
}

function getMemberDisplayName(member) {
  return (
    member?.displayName ||
    member?.fullName ||
    member?.name ||
    member?.login ||
    member?.email ||
    `User #${getMemberUserId(member)}`
  );
}

// Ověřuje aktivní stav členství podle příznaků status/state (výchozí je aktivní)
function isMemberActive(member) {
  if (!member || typeof member !== 'object') return false;
  if (typeof member.status === 'string') {
    return member.status.toUpperCase() === 'ACTIVE';
  }
  if (typeof member.state === 'string') {
    return member.state.toUpperCase() === 'ACTIVE';
  }
  return true;
}

export default function RemoveMember({
  isOpen,
  groupId,
  groupName,
  members = [],
  currentUserId = null,
  onClose,
  onMemberRemoved,
}) {
  const { t } = useTranslation();

  const [selectedUserId, setSelectedUserId] = useState('');
  const [selectedMemberForConfirm, setSelectedMemberForConfirm] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState('');

  // Filtruje členy, které lze odebrat: vylučuje aktuálního uživatele, neaktivní členy, OWNERa a jiné než MEMBER role
  const removableMembers = useMemo(() => {
    const list = Array.isArray(members) ? members : [];
    return list.filter((member) => {
      const uid = getMemberUserId(member);
      if (uid === null || uid === undefined) return false;
      if (
        currentUserId !== null &&
        currentUserId !== undefined &&
        String(uid) === String(currentUserId)
      ) {
        return false;
      }
      if (!isMemberActive(member)) return false;
      const role = getMemberRole(member);
      if (role === 'OWNER') return false;
      if (role && role !== 'MEMBER') return false;
      return true;
    });
  }, [members, currentUserId]);

  // Udržuje platné vybrané ID člena nebo automaticky volí prvního odstranitelného člena
  const effectiveSelectedUserId = useMemo(() => {
    if (removableMembers.length === 0) return '';
    const exists = removableMembers.some(
      (m) => String(getMemberUserId(m)) === String(selectedUserId)
    );
    return exists ? String(selectedUserId) : String(getMemberUserId(removableMembers[0]));
  }, [removableMembers, selectedUserId]);

  const resetState = useCallback(() => {
    setSelectedUserId('');
    setSelectedMemberForConfirm(null);
    setFormError('');
    setSubmitting(false);
  }, []);

  // Zavře modální okno a resetuje stav, pokud neprobíhá mazání
  const handleClose = useCallback(() => {
    if (submitting) return;
    resetState();
    if (typeof onClose === 'function') {
      onClose();
    }
  }, [submitting, resetState, onClose]);

  if (!isOpen) return null;

  // Ověří dostupnost vybraného člena a otevře potvrzovací krok
  const handlePrepareConfirmation = (event) => {
    event.preventDefault();
    if (submitting) return;

    setFormError('');
    if (!effectiveSelectedUserId) {
      setFormError(t('group.removeMember.memberRequired'));
      return;
    }

    const found = removableMembers.find(
      (m) => String(getMemberUserId(m)) === String(effectiveSelectedUserId)
    );

    if (!found) {
      setFormError(t('group.removeMember.memberNotAvailable'));
      return;
    }

    setSelectedMemberForConfirm(found);
  };

  // Po potvrzení smaže člena přes API, resetuje stav a vyvolá návazné callbacky
  const handleConfirmRemove = async () => {
    if (!selectedMemberForConfirm || submitting) return;

    const targetUserId = getMemberUserId(selectedMemberForConfirm);
    setFormError('');

    if (!groupId) {
      setFormError(t('group.removeMember.missingGroupId'));
      return;
    }

    if (targetUserId === null || targetUserId === undefined) {
      setFormError(t('group.removeMember.missingUserId'));
      return;
    }

    setSubmitting(true);
    try {
      const updatedGroupDetail = await deleteGroupMember(groupId, targetUserId);
      const removedMember = selectedMemberForConfirm;
      resetState();

      if (typeof onMemberRemoved === 'function') {
        onMemberRemoved(updatedGroupDetail, removedMember);
      }

      if (typeof onClose === 'function') {
        onClose();
      }
    } catch (err) {
      console.error('Failed to remove group member:', err);
      setFormError(err?.message || 'Failed to remove group member.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="modal-overlay group-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="remove-member-modal-title"
      data-testid="remove-member-modal"
    >
      <div className="group-modal-card">
        <div className="group-modal-header">
          <h3 id="remove-member-modal-title">
            {selectedMemberForConfirm
              ? t('group.removeMember.confirmTitle')
              : t('group.removeMember.title')}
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
            data-testid="remove-member-error"
          >
            {formError}
          </div>
        )}

        {!selectedMemberForConfirm ? (
          <form onSubmit={handlePrepareConfirmation} noValidate>
            <p className="group-modal-subtitle">
              {t('group.removeMember.subtitlePrefix')} <strong>{groupName}</strong>:
            </p>

            {removableMembers.length === 0 ? (
              <p className="group-modal-subtitle" data-testid="remove-member-empty">
                {t('group.removeMember.noRemovableMembers')}
              </p>
            ) : (
              <div className="group-edit-field">
                <label htmlFor="remove-member-select">
                  {t('group.removeMember.memberLabel')}
                </label>
                <select
                  id="remove-member-select"
                  value={effectiveSelectedUserId}
                  onChange={(e) => setSelectedUserId(e.target.value)}
                  disabled={submitting}
                  data-testid="remove-member-select"
                >
                  {removableMembers.map((member) => {
                    const uid = getMemberUserId(member);
                    const label = getMemberDisplayName(member);
                    const loginSuffix =
                      member?.login && !label.includes(member.login)
                        ? ` (${member.login})`
                        : '';
                    return (
                      <option key={uid} value={String(uid)}>
                        {label}
                        {loginSuffix}
                      </option>
                    );
                  })}
                </select>
              </div>
            )}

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
                className="group-validity-confirm-invalid-btn"
                disabled={submitting || removableMembers.length === 0}
                data-testid="prepare-remove-member-btn"
              >
                {t('group.removeMember.continue')}
              </button>
            </div>
          </form>
        ) : (
          <>
            <p className="group-modal-subtitle" data-testid="remove-member-confirmation-text">
              {t('group.removeMember.confirmTextPrefix')}{' '}
              <strong>{getMemberDisplayName(selectedMemberForConfirm)}</strong>{' '}
              {t('group.removeMember.confirmTextGroupPreposition')}{' '}
              <strong>{groupName}</strong>. {t('group.removeMember.permissionsLossWarning')}
            </p>

            <div className="group-validity-modal-actions">
              <button
                type="button"
                className="secondary-action-btn"
                disabled={submitting}
                data-testid="cancel-remove-member-btn"
                onClick={() => {
                  setFormError('');
                  setSelectedMemberForConfirm(null);
                }}
              >
                {t('group.removeMember.back')}
              </button>
              <button
                type="button"
                className="group-validity-confirm-invalid-btn"
                disabled={submitting}
                data-testid="confirm-remove-member-btn"
                onClick={handleConfirmRemove}
              >
                {submitting
                  ? t('group.removeMember.submitting')
                  : t('group.removeMember.confirmRemove')}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
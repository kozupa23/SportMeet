import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { currentUser, login, logout } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import AddMember from './AddMember';
import './Dashboard.css';
import './GroupDetail.css';
import './GroupEdit.css';

function normalizeUserGroups(payload) {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.content)) return payload.content;
  if (Array.isArray(payload?.items)) return payload.items;
  if (Array.isArray(payload?.groups)) return payload.groups;
  return [];
}

function getGroupId(group) {
  return group?.id ?? group?.groupId ?? null;
}

function getGroupRole(group) {
  return group?.myRole ?? group?.role ?? group?.membershipRole ?? null;
}

function isGroupValid(group) {
  if (!group || typeof group !== 'object') return true;
  if (typeof group.valid === 'boolean') return group.valid;
  if (typeof group.isValid === 'boolean') return group.isValid;
  if (typeof group.validity === 'string') {
    return group.validity.toUpperCase() !== 'INVALID';
  }
  if (typeof group.status === 'string') {
    return group.status.toUpperCase() !== 'INVALID';
  }
  return true;
}

function getCsrfToken() {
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
    // Fallback na cookie / meta tag níže
  }

  const fallbackToken = getCsrfToken();
  return fallbackToken ? { 'X-XSRF-TOKEN': fallbackToken } : {};
}

function parseJsonSafely(rawText) {
  if (!rawText) return null;
  try {
    return JSON.parse(rawText);
  } catch {
    return null;
  }
}

async function fetchMyOwnerGroups() {
  const response = await fetch('/api/v1/users/me/groups?page=0&size=100', {
    method: 'GET',
    credentials: 'include',
  });

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    throw new Error(
      data?.detail ||
        data?.message ||
        'Nepodařilo se načíst seznam vašich skupin.'
    );
  }

  const allGroups = normalizeUserGroups(data);
  return allGroups.filter((group) => getGroupRole(group) === 'OWNER');
}

async function fetchGroupDetail(groupId) {
  const response = await fetch(`/api/v1/groups/${encodeURIComponent(groupId)}`, {
    method: 'GET',
    credentials: 'include',
  });

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    if (response.status === 404) {
      throw new Error(
        'Skupina neexistuje, je zneplatněná nebo k ní nemáte přístup.'
      );
    }
    if (response.status === 403) {
      throw new Error('Nemáte oprávnění zobrazit nebo upravovat tuto skupinu.');
    }
    throw new Error(
      data?.detail ||
        data?.message ||
        'Údaje skupiny se nepodařilo načíst. Zkuste to prosím znovu.'
    );
  }

  return data;
}

async function patchGroupDetail(groupId, payload) {
  const csrfHeaders = await getCsrfHeaders();
  const response = await fetch(`/api/v1/groups/${encodeURIComponent(groupId)}`, {
    method: 'PATCH',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...csrfHeaders,
    },
    body: JSON.stringify(payload),
  });

  const rawText = await response.text().catch(() => '');
  const data = parseJsonSafely(rawText);

  if (!response.ok) {
    const serverMessage =
      data?.detail ||
      data?.message ||
      data?.error ||
      (rawText && rawText.length < 300 ? rawText : '');
    const error = new Error(
      serverMessage
        ? `${serverMessage} (HTTP ${response.status})`
        : `Uložení změn se nepodařilo. Zkuste to prosím znovu. (HTTP ${response.status})`
    );
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

async function patchGroupValidity(groupId, payload) {
  const csrfHeaders = await getCsrfHeaders();
  const response = await fetch(`/api/v1/groups/${encodeURIComponent(groupId)}/validity`, {
    method: 'PATCH',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...csrfHeaders,
    },
    body: JSON.stringify(payload),
  });

  const rawText = await response.text().catch(() => '');
  const data = parseJsonSafely(rawText);

  if (!response.ok) {
    const serverMessage =
      data?.detail ||
      data?.message ||
      data?.error ||
      (rawText && rawText.length < 300 ? rawText : '');
    const error = new Error(
      serverMessage
        ? `${serverMessage} (HTTP ${response.status})`
        : `Změna platnosti skupiny se nepodařila. (HTTP ${response.status})`
    );
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

function validateFormValues({ name, description, visibility }) {
  const trimmedName = (name || '').trim();
  if (!trimmedName) {
    return 'Název skupiny je povinný a nesmí obsahovat pouze mezery.';
  }
  if (trimmedName.length > 100) {
    return 'Název skupiny může mít nejvýše 100 znaků.';
  }
  if (typeof description === 'string' && description.length > 2000) {
    return 'Popis skupiny může mít nejvýše 2000 znaků.';
  }
  if (visibility !== 'PUBLIC' && visibility !== 'PRIVATE') {
    return 'Viditelnost skupiny musí být PUBLIC nebo PRIVATE.';
  }
  return '';
}

export default function GroupEdit({
  user: initialUser = null,
  error: navbarError = null,
  handleLogout,
}) {
  const navigate = useNavigate();
  const { groupId } = useParams();

  const [user, setUser] = useState(initialUser);
  const [authLoading, setAuthLoading] = useState(!initialUser);
  const [authError, setAuthError] = useState(navbarError || '');
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  const [ownerGroups, setOwnerGroups] = useState([]);
  const [isGroupPickerOpen, setIsGroupPickerOpen] = useState(false);

  const [groupDetail, setGroupDetail] = useState(null);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [visibility, setVisibility] = useState('PRIVATE');
  const [version, setVersion] = useState(null);

  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [validitySaving, setValiditySaving] = useState(false);
  const [isValidityModalOpen, setIsValidityModalOpen] = useState(false);
  const [isAddMemberOpen, setIsAddMemberOpen] = useState(false);

  const [pageError, setPageError] = useState('');
  const [formError, setFormError] = useState('');
  const [conflictError, setConflictError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  const applyGroupToForm = useCallback((detail) => {
    setGroupDetail(detail);
    setName(detail?.name ?? '');
    setDescription(detail?.description ?? '');
    setVisibility(detail?.visibility === 'PUBLIC' ? 'PUBLIC' : 'PRIVATE');
    setVersion(detail?.version ?? null);
    setFormError('');
    setConflictError('');
  }, []);

  useEffect(() => {
    let active = true;

    currentUser()
      .then((loggedUser) => {
        if (!active) return;
        setUser(loggedUser);
        setAuthError('');
      })
      .catch((err) => {
        if (!active) return;
        setAuthError(err?.message || '');
      })
      .finally(() => {
        if (active) setAuthLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  async function handleGroupLogout() {
    try {
      await logout();
      setUser(null);
      setGroupDetail(null);
      setOwnerGroups([]);
      setIsGroupPickerOpen(false);
      setIsValidityModalOpen(false);
      setIsAddMemberOpen(false);
      setPageError('');
      setFormError('');
      setConflictError('');
      setSuccessMessage('');
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      setAuthError(err?.message || 'Odhlášení se nepodařilo.');
    }
  }

  const loadGroupForEdit = useCallback(
    async (targetId, isCancelled = () => false) => {
      if (!targetId) return;

      if (!isCancelled()) {
        setLoading(true);
        setPageError('');
        setSuccessMessage('');
      }

      try {
        const detail = await fetchGroupDetail(targetId);
        if (isCancelled()) return;

        if (detail?.myRole && detail.myRole !== 'OWNER') {
          setGroupDetail(null);
          setPageError(
            'Úpravu základních údajů této skupiny může provádět pouze hlavní vlastník (OWNER).'
          );
          return;
        }

        applyGroupToForm(detail);
      } catch (err) {
        if (isCancelled()) return;
        setGroupDetail(null);
        setPageError(err?.message || 'Nepodařilo se načíst skupinu pro editaci.');
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [applyGroupToForm]
  );

  const initOwnerGroupsFlow = useCallback(
    async (forcePicker = false, isCancelled = () => false) => {
      if (!user) return;

      if (!isCancelled()) {
        setLoading(true);
        setPageError('');
      }

      try {
        const groups = await fetchMyOwnerGroups();
        if (isCancelled()) return;

        setOwnerGroups(groups);

        if (groupId && !forcePicker) {
          await loadGroupForEdit(groupId, isCancelled);
          return;
        }

        if (groups.length === 0) {
          setGroupDetail(null);
          setIsGroupPickerOpen(false);
          setPageError(
            'Nemáte žádnou aktivní skupinu v roli hlavního vlastníka (OWNER), kterou byste mohli upravovat.'
          );
          return;
        }

        if (groups.length === 1 && !forcePicker) {
          const singleId = getGroupId(groups[0]);
          setIsGroupPickerOpen(false);
          if (singleId) {
            navigate(`/groups/${singleId}/edit`, { replace: true });
            await loadGroupForEdit(singleId, isCancelled);
          }
          return;
        }

        setIsGroupPickerOpen(true);
      } catch (err) {
        if (isCancelled()) return;
        setPageError(err?.message || 'Nepodařilo se načíst vaše skupiny.');
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [user, groupId, loadGroupForEdit, navigate]
  );

  useEffect(() => {
    if (authLoading || !user) return;

    let cancelled = false;
    const isCancelled = () => cancelled;

    Promise.resolve().then(() => {
      if (cancelled) return;
      if (groupId) {
        loadGroupForEdit(groupId, isCancelled);
      } else {
        initOwnerGroupsFlow(false, isCancelled);
      }
    });

    return () => {
      cancelled = true;
    };
  }, [authLoading, user, groupId, loadGroupForEdit, initOwnerGroupsFlow]);

  const handleSelectGroupFromModal = async (group) => {
    const selectedId = getGroupId(group);
    if (!selectedId) return;

    setIsGroupPickerOpen(false);
    setSuccessMessage('');
    navigate(`/groups/${selectedId}/edit`);
    await loadGroupForEdit(selectedId);
  };

  const handleOpenGroupSwitcher = useCallback(async () => {
    if (!user) {
      setIsLoginOpen(true);
      return;
    }
    await initOwnerGroupsFlow(true);
  }, [user, initOwnerGroupsFlow]);

  const handleCloseGroupPicker = () => {
    setIsGroupPickerOpen(false);
    if (!groupDetail && !pageError) {
      navigate('/');
    }
  };

  const handleReloadLatestData = async () => {
    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) return;
    await loadGroupForEdit(targetId);
  };

  const handleConfirmValidityChange = async () => {
    setFormError('');
    setConflictError('');
    setSuccessMessage('');

    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) {
      setFormError('Chybí identifikátor upravované skupiny.');
      setIsValidityModalOpen(false);
      return;
    }

    const currentlyValid = isGroupValid(groupDetail);
    const nextValid = !currentlyValid;

    setValiditySaving(true);
    try {
      const payload = {
        valid: nextValid,
        ...(version !== null && version !== undefined ? { version } : {}),
      };

      const updated = await patchGroupValidity(targetId, payload);

      applyGroupToForm({
        ...groupDetail,
        ...(updated && typeof updated === 'object' ? updated : {}),
        valid:
          updated && typeof updated.valid === 'boolean' ? updated.valid : nextValid,
        version: updated?.version ?? version,
      });

      setIsValidityModalOpen(false);
      setSuccessMessage(
        nextValid
          ? 'Platnost skupiny byla obnovena (skupina je nyní platná).'
          : 'Skupina byla označena jako neplatná.'
      );
    } catch (err) {
      setIsValidityModalOpen(false);
      if (err?.status === 409) {
        setConflictError(
          'Skupina byla mezitím upravena. Změna platnosti nebyla provedena. Načtěte prosím aktuální údaje skupiny a akci zopakujte.'
        );
      } else {
        setFormError(err?.message || 'Změna platnosti skupiny se nepodařila.');
      }
    } finally {
      setValiditySaving(false);
    }
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    setFormError('');
    setConflictError('');
    setSuccessMessage('');

    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) {
      setFormError('Chybí identifikátor upravované skupiny.');
      return;
    }

    const validationMessage = validateFormValues({ name, description, visibility });
    if (validationMessage) {
      setFormError(validationMessage);
      return;
    }

    setSaving(true);
    try {
      const payload = {
        name: name.trim(),
        description,
        visibility,
        ...(version !== null && version !== undefined ? { version } : {}),
      };

      const updatedDetail = await patchGroupDetail(targetId, payload);

      if (updatedDetail && typeof updatedDetail === 'object') {
        applyGroupToForm({
          ...groupDetail,
          ...updatedDetail,
          name: updatedDetail.name ?? payload.name,
          description:
            updatedDetail.description !== undefined
              ? updatedDetail.description
              : payload.description,
          visibility: updatedDetail.visibility ?? payload.visibility,
          version: updatedDetail.version ?? version,
        });
      }

      setSuccessMessage('Údaje skupiny byly úspěšně uloženy.');
    } catch (err) {
      if (err?.status === 409) {
        setConflictError(
          'Skupina byla mezitím upravena. Vaše změny nebyly uloženy, aby nedošlo k přepsání novějších dat. Načtěte prosím aktuální údaje skupiny a úpravu zopakujte.'
        );
      } else {
        setFormError(err?.message || 'Uložení změn se nepodařilo.');
      }
    } finally {
      setSaving(false);
    }
  };

  const handleMemberAdded = async (updatedDetail) => {
    const targetId = groupId || getGroupId(groupDetail);

    if (updatedDetail && typeof updatedDetail === 'object') {
      applyGroupToForm({
        ...groupDetail,
        ...updatedDetail,
        version: updatedDetail.version ?? version,
      });
    } else if (targetId) {
      await loadGroupForEdit(targetId);
    }

    setFormError('');
    setConflictError('');
    setSuccessMessage('Člen byl úspěšně přidán do skupiny.');
  };

  const activeGroupId = groupId || getGroupId(groupDetail);
  const currentValid = isGroupValid(groupDetail);
  const isOwner = groupDetail?.myRole === 'OWNER';
  const isBusy = saving || validitySaving;

  const pageActions = useMemo(() => {
    if (!groupDetail) return [];

    const actions = [
      {
        id: 'switch-owner-group',
        label: 'Vybrat jinou skupinu',
        testId: 'switch-owner-group-btn',
        disabled: isBusy,
        onClick: handleOpenGroupSwitcher,
      },
    ];

    if (activeGroupId) {
      actions.push({
        id: 'back-to-detail',
        label: 'Zpět na detail skupiny',
        testId: 'group-edit-detail-btn',
        disabled: isBusy,
        onClick: () => navigate(`/groups/${activeGroupId}`),
      });
    }

    if (isOwner && currentValid) {
      actions.push({
        id: 'add-member',
        label: 'Přidat člena',
        testId: 'group-edit-add-member-btn',
        disabled: isBusy,
        onClick: () => {
          setFormError('');
          setSuccessMessage('');
          setIsAddMemberOpen(true);
        },
      });
    }

    if (isOwner) {
      actions.push({
        id: 'toggle-validity',
        label: 'Změnit platnost skupiny',
        testId: 'toggle-group-validity-btn',
        danger: true,
        disabled: isBusy,
        onClick: () => setIsValidityModalOpen(true),
      });
    }

    return actions;
  }, [
    groupDetail,
    activeGroupId,
    isOwner,
    currentValid,
    isBusy,
    navigate,
    handleOpenGroupSwitcher,
  ]);

  return (
    <div className="dashboard-layout group-detail-layout" data-testid="group-edit-container">
      <Navbar
        user={user}
        error={authError}
        handleLogout={handleGroupLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
        pageActions={pageActions}
      />

      <main className="dashboard-main group-detail-main">
        <div className="sportmeet-wrapper group-detail-wrapper">
          {authLoading || loading ? (
            <div className="group-detail-card">
              <div className="group-detail-state" role="status" data-testid="group-edit-loading">
                Načítám údaje...
              </div>
            </div>
          ) : !user ? (
            <div className="group-detail-card">
              <div className="group-detail-notice" role="status">
                <p>Pro úpravu skupiny se prosím přihlaste.</p>
                <button
                  type="button"
                  className="primary-action-btn group-detail-primary-btn"
                  onClick={() => setIsLoginOpen(true)}
                >
                  Přihlásit se
                </button>
              </div>
            </div>
          ) : pageError ? (
            <div className="group-detail-card">
              <div className="group-detail-error" role="alert" data-testid="group-edit-error">
                <p>{pageError}</p>
                <div className="group-detail-error-actions">
                  {ownerGroups.length > 1 && (
                    <button
                      type="button"
                      className="secondary-action-btn"
                      onClick={() => setIsGroupPickerOpen(true)}
                    >
                      Vybrat jinou skupinu
                    </button>
                  )}
                  <button
                    type="button"
                    className="secondary-action-btn"
                    onClick={() => navigate('/')}
                  >
                    Zpět na přehled
                  </button>
                </div>
              </div>
            </div>
          ) : groupDetail ? (
            <>
              <div className="group-outside-header">
                <h1 className="group-name-title" data-testid="group-edit-title">
                  {groupDetail.name}
                  {!currentValid && (
                    <span className="group-invalid-badge" data-testid="group-invalid-label">
                      {' '}
                      (Neplatná)
                    </span>
                  )}
                </h1>
                <p className="group-visibility-text">
                  Upravte základní údaje skupiny. Změny se projeví po uložení.
                </p>
              </div>

              <div className="group-detail-card">
                <form
                  className="group-edit-form"
                  onSubmit={handleSubmit}
                  noValidate
                  data-testid="group-edit-form"
                >
                  {successMessage && (
                    <div className="group-edit-alert success" role="status" data-testid="group-edit-success">
                      {successMessage}
                    </div>
                  )}

                  {conflictError && (
                    <div className="group-edit-alert conflict" role="alert" data-testid="group-edit-conflict">
                      <p>{conflictError}</p>
                      <button
                        type="button"
                        className="secondary-action-btn"
                        onClick={handleReloadLatestData}
                        disabled={isBusy}
                        data-testid="reload-latest-group-btn"
                      >
                        Načíst aktuální údaje
                      </button>
                    </div>
                  )}

                  {formError && (
                    <div className="group-edit-alert error" role="alert" data-testid="group-edit-form-error">
                      {formError}
                    </div>
                  )}

                  <div className="group-edit-field">
                    <label htmlFor="group-edit-name">Název skupiny *</label>
                    <input
                      id="group-edit-name"
                      type="text"
                      value={name}
                      onChange={(e) => setName(e.target.value)}
                      maxLength={100}
                      required
                      disabled={isBusy}
                      data-testid="group-edit-name-input"
                    />
                  </div>

                  <div className="group-edit-field">
                    <label htmlFor="group-edit-description">Popis skupiny</label>
                    <textarea
                      id="group-edit-description"
                      rows={5}
                      value={description}
                      onChange={(e) => setDescription(e.target.value)}
                      maxLength={2000}
                      placeholder="Nepovinný popis skupiny..."
                      disabled={isBusy}
                      data-testid="group-edit-description-input"
                    />
                  </div>

                  <div className="group-edit-field">
                    <label htmlFor="group-edit-visibility">Viditelnost skupiny</label>
                    <select
                      id="group-edit-visibility"
                      value={visibility}
                      onChange={(e) => setVisibility(e.target.value)}
                      disabled={isBusy}
                      data-testid="group-edit-visibility-select"
                    >
                      <option value="PUBLIC">Veřejná (PUBLIC)</option>
                      <option value="PRIVATE">Soukromá (PRIVATE)</option>
                    </select>
                  </div>

                  <div className="group-edit-actions">
                    <button
                      type="submit"
                      className="primary-action-btn"
                      disabled={isBusy}
                      data-testid="group-edit-submit-btn"
                    >
                      {saving ? 'Ukládám...' : 'Uložit změny'}
                    </button>
                  </div>
                </form>
              </div>
            </>
          ) : null}
        </div>
      </main>

      {user && groupDetail && (
        <AddMember
          isOpen={isAddMemberOpen}
          groupId={activeGroupId}
          groupName={groupDetail.name}
          existingMembers={Array.isArray(groupDetail.members) ? groupDetail.members : []}
          onClose={() => setIsAddMemberOpen(false)}
          onMemberAdded={handleMemberAdded}
        />
      )}

      {user && isValidityModalOpen && groupDetail && (
        <div
          className="modal-overlay group-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="group-validity-modal-title"
          data-testid="group-validity-modal"
        >
          <div className="group-modal-card">
            <div className="group-modal-header">
              <h3 id="group-validity-modal-title">
                {currentValid ? 'Zneplatnění skupiny' : 'Opětovná aktivace skupiny'}
              </h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label="Zavřít modální okno"
                onClick={() => setIsValidityModalOpen(false)}
                disabled={validitySaving}
              >
                ×
              </button>
            </div>

            {currentValid ? (
              <p className="group-modal-subtitle">
                Opravdu chcete zneplatnit skupinu <strong>{groupDetail.name}</strong>? Ostatním
                uživatelům bude znemožněno běžné používání skupiny a navazujících
                funkcí. Historická data zůstanou zachována a jednotlivé akce se nezruší.
              </p>
            ) : (
              <p className="group-modal-subtitle">
                Opravdu chcete obnovit platnost skupiny <strong>{groupDetail.name}</strong>? Po
                potvrzení bude skupina opět platná a běžné funkce skupiny budou zpřístupněny.
              </p>
            )}

            <div className="group-validity-modal-actions">
              <button
                type="button"
                className="secondary-action-btn"
                onClick={() => setIsValidityModalOpen(false)}
                disabled={validitySaving}
              >
                Zrušit
              </button>
              <button
                type="button"
                className={currentValid ? 'group-validity-confirm-invalid-btn' : 'primary-action-btn'}
                onClick={handleConfirmValidityChange}
                disabled={validitySaving}
                data-testid="confirm-group-validity-btn"
              >
                {validitySaving
                  ? 'Ukládám...'
                  : currentValid
                    ? 'Potvrdit zneplatnění'
                    : 'Potvrdit aktivaci'}
              </button>
            </div>
          </div>
        </div>
      )}

      {user && isGroupPickerOpen && (
        <div
          className="modal-overlay group-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="group-edit-picker-title"
          data-testid="group-edit-picker-modal"
        >
          <div className="group-modal-card">
            <div className="group-modal-header">
              <h3 id="group-edit-picker-title">Vyberte skupinu k editaci</h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label="Zavřít modální okno"
                onClick={handleCloseGroupPicker}
              >
                ×
              </button>
            </div>

            <p className="group-modal-subtitle">
              Jste hlavním vlastníkem více skupin. Vyberte skupinu, kterou chcete upravit:
            </p>

            <ul className="group-picker-list" data-testid="group-edit-picker-list">
              {ownerGroups.map((group) => {
                const id = getGroupId(group);
                const role = getGroupRole(group);

                return (
                  <li key={id ?? group.name}>
                    <button
                      type="button"
                      className="group-picker-item"
                      onClick={() => handleSelectGroupFromModal(group)}
                      data-testid={`select-edit-group-${id}`}
                    >
                      <span className="group-picker-name">{group.name}</span>
                      {role && (
                        <span className="group-picker-role">{role}</span>
                      )}
                    </button>
                  </li>
                );
              })}
            </ul>
          </div>
        </div>
      )}

      <LoginForm
        isOpen={isLoginOpen}
        onClose={() => setIsLoginOpen(false)}
        onLoginSuccess={async (email, password) => {
          await login(email, password);
          const loggedUser = await currentUser();
          setUser(loggedUser);
          setAuthError('');
          setPageError('');
          setIsLoginOpen(false);
        }}
      />
    </div>
  );
}
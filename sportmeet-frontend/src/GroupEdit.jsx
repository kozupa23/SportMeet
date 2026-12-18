import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { currentUser, login, logout } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import AddMember from './AddMember';
import RemoveMember from './RemoveMember';
import './Dashboard.css';
import './GroupDetail.css';
import './GroupEdit.css';

const ROLE_KEYS = {
  OWNER: 'group.role.OWNER',
  SECONDARY_OWNER: 'group.role.SECONDARY_OWNER',
  MEMBER: 'group.role.MEMBER',
};

const ROLE_ORDER = {
  OWNER: 0,
  SECONDARY_OWNER: 1,
  MEMBER: 2,
};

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

function getMemberName(member, t) {
  return (
    member?.displayName ||
    member?.fullName ||
    member?.name ||
    member?.username ||
    (member?.userId ? `${t('group.member.userPrefix')}${member.userId}` : t('group.member.fallbackName'))
  );
}

function getMemberRole(member) {
  return member?.role ?? member?.membershipRole ?? null;
}

// Vyhodnocuje platnost skupiny z různých příznaků a ve výchozím stavu ji bere jako platnou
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

// Načítá pouze skupiny, kde má přihlášený uživatel roli OWNER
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
        `Failed to fetch user groups (HTTP ${response.status}).`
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
      throw new Error('Group does not exist, is invalid, or you do not have access to it.');
    }
    if (response.status === 403) {
      throw new Error('You do not have permission to view or edit this group.');
    }
    throw new Error(
      data?.detail ||
        data?.message ||
        `Failed to load group details (HTTP ${response.status}).`
    );
  }

  return data;
}

// Ukládá upravené údaje skupiny a předává HTTP status/data pro rozpoznání konfliktu verzí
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
        : `Failed to save group changes (HTTP ${response.status}).`
    );
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

// Mění platnost skupiny a zachovává HTTP status/data při chybě nebo konfliktu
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
        : `Failed to update group validity (HTTP ${response.status}).`
    );
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

// Validuje povinný oříznutý název, maximální délky textových polí a povolenou viditelnost
function validateFormValues({ name, description, visibility }, t) {
  const trimmedName = (name || '').trim();
  if (!trimmedName) {
    return t('group.edit.nameRequired');
  }
  if (trimmedName.length > 100) {
    return t('group.edit.nameMax');
  }
  if (typeof description === 'string' && description.length > 2000) {
    return t('group.edit.descMax');
  }
  if (visibility !== 'PUBLIC' && visibility !== 'PRIVATE') {
    return t('group.edit.visibilityInvalid');
  }
  return '';
}

export default function GroupEdit({
  user: initialUser = null,
  error: navbarError = null,
  handleLogout,
}) {
  const { t, i18n } = useTranslation();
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
  const [isRemoveMemberOpen, setIsRemoveMemberOpen] = useState(false);

  const [pageError, setPageError] = useState('');
  const [formError, setFormError] = useState('');
  const [conflictError, setConflictError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  const formatRoleLabel = useCallback(
    (role) => {
      if (!role) return null;
      return ROLE_KEYS[role] ? t(ROLE_KEYS[role]) : role;
    },
    [t]
  );

  // Naplňuje formulářová pole a verzi aktuálními daty skupiny a čistí validační/konfliktní chyby
  const applyGroupToForm = useCallback((detail) => {
    setGroupDetail(detail);
    setName(detail?.name ?? '');
    setDescription(detail?.description ?? '');
    setVisibility(detail?.visibility === 'PUBLIC' ? 'PUBLIC' : 'PRIVATE');
    setVersion(detail?.version ?? null);
    setFormError('');
    setConflictError('');
  }, []);

  // Ověřuje přihlášeného uživatele při načtení komponenty
  useEffect(() => {
    let active = true;

    currentUser()
      .then((loggedUser) => {
        if (!active) return;
        setUser(loggedUser);
        setAuthError('');
      })
      .catch((err) => {
        console.error('Failed to fetch current user:', err);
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

  // Odhlašuje uživatele a resetuje stavy editace, modálů i zpráv
  async function handleGroupLogout() {
    try {
      await logout();
      setUser(null);
      setGroupDetail(null);
      setOwnerGroups([]);
      setIsGroupPickerOpen(false);
      setIsValidityModalOpen(false);
      setIsAddMemberOpen(false);
      setIsRemoveMemberOpen(false);
      setPageError('');
      setFormError('');
      setConflictError('');
      setSuccessMessage('');
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      console.error('Failed to sign out:', err);
      setAuthError(err?.message || 'Failed to sign out.');
    }
  }

  // Načítá detail skupiny pro úpravy a ověřuje, zda má uživatel roli OWNER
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
          setPageError(t('group.edit.ownerOnlyError'));
          return;
        }

        applyGroupToForm(detail);
      } catch (err) {
        console.error('Failed to load group for edit:', err);
        if (isCancelled()) return;
        setGroupDetail(null);
        setPageError(err?.message || 'Failed to load group for editing.');
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [applyGroupToForm, t]
  );

  // Řídí tok skupin vlastníka podle přítomnosti groupId a počtu vlastněných skupin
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
          setPageError(t('group.edit.noOwnerGroups'));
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
        console.error('Failed to load owner groups:', err);
        if (isCancelled()) return;
        setPageError(err?.message || 'Failed to load user groups.');
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [user, groupId, loadGroupForEdit, navigate, t]
  );

  // Spouští načtení skupiny k úpravě nebo tok skupin vlastníka po ověření uživatele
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

  // Přepíná editovanou skupinu po výběru v modálním okně
  const handleSelectGroupFromModal = async (group) => {
    const selectedId = getGroupId(group);
    if (!selectedId) return;

    setIsGroupPickerOpen(false);
    setSuccessMessage('');
    navigate(`/groups/${selectedId}/edit`);
    await loadGroupForEdit(selectedId);
  };

  // Otevírá přepínač skupin vlastníka nebo vyžaduje přihlášení
  const handleOpenGroupSwitcher = useCallback(async () => {
    if (!user) {
      setIsLoginOpen(true);
      return;
    }
    await initOwnerGroupsFlow(true);
  }, [user, initOwnerGroupsFlow]);

  // Zavře výběr skupiny a v případě chybějící skupiny i chyby naviguje na přehled
  const handleCloseGroupPicker = () => {
    setIsGroupPickerOpen(false);
    if (!groupDetail && !pageError) {
      navigate('/');
    }
  };

  // Znovu načítá aktuální data skupiny ze serveru (např. po konfliktu verzí)
  const handleReloadLatestData = async () => {
    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) return;
    await loadGroupForEdit(targetId);
  };

  // Přepíná platnost skupiny s optimální shodou verze a řeší konflikt 409
  const handleConfirmValidityChange = async () => {
    setFormError('');
    setConflictError('');
    setSuccessMessage('');

    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) {
      setFormError(t('group.edit.missingId'));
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
          ? t('group.edit.validityRestoredSuccess')
          : t('group.edit.validityInvalidatedSuccess')
      );
    } catch (err) {
      console.error('Failed to change group validity:', err);
      setIsValidityModalOpen(false);
      if (err?.status === 409) {
        setConflictError(t('group.edit.conflictValidity'));
      } else {
        setFormError(err?.message || 'Failed to update group validity.');
      }
    } finally {
      setValiditySaving(false);
    }
  };

  // Validuje a odesílá změny údajů skupiny včetně verze a ošetřuje konflikt 409
  const handleSubmit = async (event) => {
    event.preventDefault();
    setFormError('');
    setConflictError('');
    setSuccessMessage('');

    const targetId = groupId || getGroupId(groupDetail);
    if (!targetId) {
      setFormError(t('group.edit.missingId'));
      return;
    }

    const validationMessage = validateFormValues({ name, description, visibility }, t);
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

      setSuccessMessage(t('group.edit.savedSuccess'));
    } catch (err) {
      console.error('Failed to save group changes:', err);
      if (err?.status === 409) {
        setConflictError(t('group.edit.conflictSave'));
      } else {
        setFormError(err?.message || 'Failed to save group changes.');
      }
    } finally {
      setSaving(false);
    }
  };

  // Po přidání člena aktualizuje detail z vrácených dat nebo znovunačtením a zobrazí hlášku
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
    setSuccessMessage(t('group.edit.memberAddedSuccess'));
  };

  // Po odebrání člena aktualizuje detail z vrácených dat nebo znovunačtením a zobrazí hlášku
  const handleMemberRemoved = async (updatedDetail) => {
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
    setSuccessMessage(t('group.edit.memberRemovedSuccess'));
  };

  const activeGroupId = groupId || getGroupId(groupDetail);
  const currentValid = isGroupValid(groupDetail);
  const isOwner = groupDetail?.myRole === 'OWNER';
  const isBusy = saving || validitySaving;

  const members = Array.isArray(groupDetail?.members) ? groupDetail.members : null;

  // Řadí členy podle role a následně podle jména v aktivním jazyce
  const sortedMembers = useMemo(() => {
    if (!members) return [];
    return [...members].sort((a, b) => {
      const roleA = ROLE_ORDER[getMemberRole(a)] ?? 99;
      const roleB = ROLE_ORDER[getMemberRole(b)] ?? 99;
      if (roleA !== roleB) return roleA - roleB;
      return getMemberName(a, t).localeCompare(getMemberName(b, t), i18n.language);
    });
  }, [members, t, i18n.language]);

  // Sestavuje dostupné akce podle oprávnění vlastníka, platnosti skupiny a probíhajícího ukládání
  const pageActions = useMemo(() => {
    if (!groupDetail) return [];

    const actions = [
      {
        id: 'switch-owner-group',
        label: t('group.edit.switchGroup'),
        testId: 'switch-owner-group-btn',
        disabled: isBusy,
        onClick: handleOpenGroupSwitcher,
      },
    ];

    if (activeGroupId) {
      actions.push({
        id: 'back-to-detail',
        label: t('group.edit.backToDetail'),
        testId: 'group-edit-detail-btn',
        disabled: isBusy,
        onClick: () => navigate(`/groups/${activeGroupId}`),
      });
    }

    if (isOwner && currentValid) {
      actions.push({
        id: 'add-member',
        label: t('group.edit.addMember'),
        testId: 'group-edit-add-member-btn',
        disabled: isBusy,
        onClick: () => {
          setFormError('');
          setSuccessMessage('');
          setIsAddMemberOpen(true);
        },
      });

      actions.push({
        id: 'remove-member',
        label: t('group.edit.removeMember'),
        testId: 'group-edit-remove-member-btn',
        disabled: isBusy,
        onClick: () => {
          setFormError('');
          setSuccessMessage('');
          setIsRemoveMemberOpen(true);
        },
      });
    }

    // TODO: Akce "Změnit platnost skupiny" je zatím záměrně skrytá (neviditelná).
    // Až bude potřeba ji opět zobrazit v menu Možnosti v Navbaru, odkomentuj blok níže:
    // if (isOwner) {
    //   actions.push({
    //     id: 'toggle-validity',
    //     label: t('group.edit.toggleValidity'),
    //     testId: 'toggle-group-validity-btn',
    //     danger: true,
    //     disabled: isBusy,
    //     onClick: () => setIsValidityModalOpen(true),
    //   });
    // }

    return actions;
  }, [
    groupDetail,
    activeGroupId,
    isOwner,
    currentValid,
    isBusy,
    navigate,
    handleOpenGroupSwitcher,
    t,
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
                {t('common.loading')}
              </div>
            </div>
          ) : !user ? (
            <div className="group-detail-card">
              <div className="group-detail-notice" role="status">
                <p>{t('group.edit.loginRequired')}</p>
                <button
                  type="button"
                  className="primary-action-btn group-detail-primary-btn"
                  onClick={() => setIsLoginOpen(true)}
                >
                  {t('common.signIn')}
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
                      {t('group.edit.switchGroup')}
                    </button>
                  )}
                  <button
                    type="button"
                    className="secondary-action-btn"
                    onClick={() => navigate('/')}
                  >
                    {t('common.backToDashboard')}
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
                      {t('group.edit.invalidBadge')}
                    </span>
                  )}
                </h1>
                <p className="group-visibility-text">{t('group.edit.subtitle')}</p>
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
                        {t('group.edit.reloadLatest')}
                      </button>
                    </div>
                  )}

                  {formError && (
                    <div className="group-edit-alert error" role="alert" data-testid="group-edit-form-error">
                      {formError}
                    </div>
                  )}

                  <div className="group-edit-field">
                    <label htmlFor="group-edit-name">{t('group.edit.nameLabel')}</label>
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
                    <label htmlFor="group-edit-description">{t('group.edit.descriptionLabel')}</label>
                    <textarea
                      id="group-edit-description"
                      rows={5}
                      value={description}
                      onChange={(e) => setDescription(e.target.value)}
                      maxLength={2000}
                      placeholder={t('group.edit.descriptionPlaceholder')}
                      disabled={isBusy}
                      data-testid="group-edit-description-input"
                    />
                  </div>

                  <div className="group-edit-field">
                    <label htmlFor="group-edit-visibility">{t('group.edit.visibilityLabel')}</label>
                    <select
                      id="group-edit-visibility"
                      value={visibility}
                      onChange={(e) => setVisibility(e.target.value)}
                      disabled={isBusy}
                      data-testid="group-edit-visibility-select"
                    >
                      <option value="PUBLIC">{t('group.edit.visibilityPublic')}</option>
                      <option value="PRIVATE">{t('group.edit.visibilityPrivate')}</option>
                    </select>
                  </div>

                  <div className="group-edit-actions">
                    <button
                      type="submit"
                      className="primary-action-btn"
                      disabled={isBusy}
                      data-testid="group-edit-submit-btn"
                    >
                      {saving ? t('common.saving') : t('group.edit.saveChanges')}
                    </button>
                  </div>
                </form>

                <hr className="group-detail-divider" />

                <section className="group-members-section" aria-labelledby="group-edit-members-heading">
                  <div className="group-members-header">
                    <h2 id="group-edit-members-heading">{t('group.detail.membersHeading')}</h2>
                    {members && (
                      <span className="members-count-badge" data-testid="group-edit-members-count">
                        {sortedMembers.length}
                      </span>
                    )}
                  </div>

                  {!members ? (
                    <p className="group-members-restricted" data-testid="group-edit-members-restricted">
                      {t('group.detail.membersRestricted')}
                    </p>
                  ) : sortedMembers.length === 0 ? (
                    <p className="group-members-empty" data-testid="group-edit-no-members">
                      {t('group.detail.noMembers')}
                    </p>
                  ) : (
                    <ul className="group-members-list" data-testid="group-edit-members-list">
                      {sortedMembers.map((member, index) => {
                        const role = getMemberRole(member);
                        const roleClass = role ? `role-${role.toLowerCase()}` : 'role-unknown';
                        const memberName = getMemberName(member, t);
                        const memberKey =
                          member?.userId ?? member?.id ?? `${memberName}-${index}`;

                        return (
                          <li
                            key={memberKey}
                            className={`group-member-item ${roleClass}`}
                            data-testid="group-edit-member-item"
                          >
                            <div className="member-identity">
                              <span className="member-name">{memberName}</span>
                            </div>

                            {role && (
                              <span className={`member-role-badge ${roleClass}`}>
                                {formatRoleLabel(role)}
                              </span>
                            )}
                          </li>
                        );
                      })}
                    </ul>
                  )}
                </section>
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

      {user && groupDetail && (
        <RemoveMember
          isOpen={isRemoveMemberOpen}
          groupId={activeGroupId}
          groupName={groupDetail.name}
          members={Array.isArray(groupDetail.members) ? groupDetail.members : []}
          currentUserId={user?.id ?? user?.userId ?? null}
          onClose={() => setIsRemoveMemberOpen(false)}
          onMemberRemoved={handleMemberRemoved}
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
                {currentValid
                  ? t('group.edit.validityModalTitleInvalid')
                  : t('group.edit.validityModalTitleActivate')}
              </h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label={t('common.closeModal')}
                onClick={() => setIsValidityModalOpen(false)}
                disabled={validitySaving}
              >
                ×
              </button>
            </div>

            {currentValid ? (
              <p className="group-modal-subtitle">
                {t('group.edit.validityConfirmInvalidDescPrefix')}{' '}
                <strong>{groupDetail.name}</strong>
                {t('group.edit.validityConfirmInvalidDescSuffix')}
              </p>
            ) : (
              <p className="group-modal-subtitle">
                {t('group.edit.validityConfirmActivateDescPrefix')}{' '}
                <strong>{groupDetail.name}</strong>
                {t('group.edit.validityConfirmActivateDescSuffix')}
              </p>
            )}

            <div className="group-validity-modal-actions">
              <button
                type="button"
                className="secondary-action-btn"
                onClick={() => setIsValidityModalOpen(false)}
                disabled={validitySaving}
              >
                {t('common.cancel')}
              </button>
              <button
                type="button"
                className={currentValid ? 'group-validity-confirm-invalid-btn' : 'primary-action-btn'}
                onClick={handleConfirmValidityChange}
                disabled={validitySaving}
                data-testid="confirm-group-validity-btn"
              >
                {validitySaving
                  ? t('common.saving')
                  : currentValid
                    ? t('group.edit.confirmInvalidateBtn')
                    : t('group.edit.confirmActivateBtn')}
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
              <h3 id="group-edit-picker-title">{t('group.edit.pickerTitle')}</h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label={t('common.closeModal')}
                onClick={handleCloseGroupPicker}
              >
                ×
              </button>
            </div>

            <p className="group-modal-subtitle">{t('group.edit.pickerSubtitle')}</p>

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
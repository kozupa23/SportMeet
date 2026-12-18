import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { currentUser, login, logout } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import './Dashboard.css';
import './GroupDetail.css';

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

// Sjednocuje různé možné tvary seznamu skupin z API do pole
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

// Určuje zobrazované jméno člena podle dostupných polí s fallbackem na ID nebo výchozí text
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

// Načítá seznam skupin aktuálního uživatele a při chybě vrací srozumitelnou zprávu
async function fetchMyGroups() {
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

  return normalizeUserGroups(data);
}

// Načítá detail konkrétní skupiny a mapuje klíčové stavové kódy (404, 403)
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
      throw new Error('You do not have permission to view this group content.');
    }
    throw new Error(
      data?.detail ||
        data?.message ||
        `Failed to load group detail (HTTP ${response.status}).`
    );
  }

  return data;
}

export default function GroupDetail({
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

  const [myGroups, setMyGroups] = useState([]);
  const [isGroupPickerOpen, setIsGroupPickerOpen] = useState(false);

  const [groupDetail, setGroupDetail] = useState(null);
  const [loading, setLoading] = useState(false);
  const [pageError, setPageError] = useState('');

  const formatRoleLabel = useCallback(
    (role) => {
      if (!role) return null;
      return ROLE_KEYS[role] ? t(ROLE_KEYS[role]) : role;
    },
    [t]
  );

  // Převádí hodnotu viditelnosti na odpovídající větu podle jazyka
  const getVisibilitySentence = useCallback(
    (visibility) => {
      const normalized = (visibility || '').toUpperCase();
      if (normalized === 'PUBLIC') {
        return t('group.visibility.publicSentence');
      }
      if (normalized === 'PRIVATE') {
        return t('group.visibility.privateSentence');
      }
      return null;
    },
    [t]
  );

  // Při startu ověřuje aktuálně přihlášeného uživatele s ochranou proti zápisu po unmountu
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

  // Odhlašuje uživatele a čistí stav stránky i navázané modály
  async function handleGroupLogout() {
    try {
      await logout();
      setUser(null);
      setGroupDetail(null);
      setMyGroups([]);
      setIsGroupPickerOpen(false);
      setPageError('');
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      console.error('Failed to sign out:', err);
      setAuthError(err?.message || 'Failed to sign out.');
    }
  }

  // Načítá detail skupiny pro zadané ID a řídí stavy načítání, dat a chyby
  const loadDetailById = useCallback(async (targetId, isCancelled = () => false) => {
    if (!targetId) return;
    if (!isCancelled()) {
      setLoading(true);
      setPageError('');
    }
    try {
      const detail = await fetchGroupDetail(targetId);
      if (isCancelled()) return;
      setGroupDetail(detail);
    } catch (err) {
      console.error('Failed to load group detail:', err);
      if (isCancelled()) return;
      setGroupDetail(null);
      setPageError(err?.message || 'Failed to load group detail.');
    } finally {
      if (!isCancelled()) setLoading(false);
    }
  }, []);

  // Řídí vstupní tok skupin: detail podle URL, prázdný stav, jediná skupina nebo výběr z více skupin
  const initUserGroupsFlow = useCallback(
    async (forcePicker = false, isCancelled = () => false) => {
      if (!user) return;

      if (!isCancelled()) {
        setLoading(true);
        setPageError('');
      }

      try {
        const groups = await fetchMyGroups();
        if (isCancelled()) return;
        setMyGroups(groups);

        if (groupId && !forcePicker) {
          await loadDetailById(groupId, isCancelled);
          return;
        }

        if (groups.length === 0) {
          setGroupDetail(null);
          setIsGroupPickerOpen(false);
          setPageError(t('group.detail.noMembership'));
          return;
        }

        if (groups.length === 1 && !forcePicker) {
          const singleId = getGroupId(groups[0]);
          setIsGroupPickerOpen(false);
          if (singleId) {
            navigate(`/groups/${singleId}`, { replace: true });
            await loadDetailById(singleId, isCancelled);
          }
          return;
        }

        setIsGroupPickerOpen(true);
      } catch (err) {
        console.error('Failed to load user groups:', err);
        if (isCancelled()) return;
        setPageError(err?.message || 'Failed to load user groups.');
      } finally {
        if (!isCancelled()) setLoading(false);
      }
    },
    [user, groupId, loadDetailById, navigate, t]
  );

  // Spouští načtení detailu nebo toku skupin po dokončení ověření přihlášeného uživatele
  useEffect(() => {
    if (authLoading || !user) return;

    let cancelled = false;
    const isCancelled = () => cancelled;

    Promise.resolve().then(() => {
      if (cancelled) return;
      if (groupId) {
        loadDetailById(groupId, isCancelled);
      } else {
        initUserGroupsFlow(false, isCancelled);
      }
    });

    return () => {
      cancelled = true;
    };
  }, [authLoading, user, groupId, loadDetailById, initUserGroupsFlow]);

  // Po výběru skupiny v modálu zavře modál, změní URL a načte detail zvolené skupiny
  const handleSelectGroupFromModal = async (group) => {
    const selectedId = getGroupId(group);
    if (!selectedId) return;

    setIsGroupPickerOpen(false);
    navigate(`/groups/${selectedId}`);
    await loadDetailById(selectedId);
  };

  // Otevírá přepínač skupin nebo vyžaduje přihlášení, pokud není uživatel přihlášen
  const handleOpenGroupSwitcher = useCallback(async () => {
    if (!user) {
      setIsLoginOpen(true);
      return;
    }
    await initUserGroupsFlow(true);
  }, [user, initUserGroupsFlow]);

  const visibleGroupDetail = user ? groupDetail : null;

  // Zavře výběr skupiny a v případě chybějícího detailu i chyby vrátí na hlavní přehled
  const handleCloseGroupPicker = () => {
    setIsGroupPickerOpen(false);
    if (!visibleGroupDetail && !pageError) {
      navigate('/');
    }
  };

  const activeGroupId = groupId || getGroupId(visibleGroupDetail);
  const canEditGroup = visibleGroupDetail?.myRole === 'OWNER';

  // Sestavuje akce stránky podle role uživatele a aktuálního stavu načítání
  const pageActions = useMemo(() => {
    if (!visibleGroupDetail) return [];

    const actions = [];

    if (canEditGroup) {
      actions.push({
        id: 'edit-group',
        label: t('group.detail.editGroup'),
        testId: 'detail-edit-group-btn',
        disabled: loading,
        onClick: () =>
          navigate(activeGroupId ? `/groups/${activeGroupId}/edit` : '/groups/edit'),
      });
    }

    actions.push({
      id: 'switch-group',
      label: t('group.detail.switchGroup'),
      testId: 'switch-group-btn',
      disabled: loading,
      onClick: handleOpenGroupSwitcher,
    });

    return actions;
  }, [
    visibleGroupDetail,
    canEditGroup,
    activeGroupId,
    loading,
    navigate,
    handleOpenGroupSwitcher,
    t,
  ]);

  const visibilitySentence = getVisibilitySentence(visibleGroupDetail?.visibility);
  const members = Array.isArray(visibleGroupDetail?.members)
    ? visibleGroupDetail.members
    : null;

  // Řadí členy primárně podle priority role a sekundárně podle jména v aktuálním jazyce
  const sortedMembers = members
    ? [...members].sort((a, b) => {
        const roleA = ROLE_ORDER[getMemberRole(a)] ?? 99;
        const roleB = ROLE_ORDER[getMemberRole(b)] ?? 99;
        if (roleA !== roleB) return roleA - roleB;
        return getMemberName(a, t).localeCompare(getMemberName(b, t), i18n.language);
      })
    : [];

  return (
    <div className="dashboard-layout group-detail-layout" data-testid="group-detail-container">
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
              <div className="group-detail-state" role="status" data-testid="group-detail-loading">
                {t('common.loading')}
              </div>
            </div>
          ) : !user ? (
            <div className="group-detail-card">
              <div className="group-detail-notice" role="status">
                <p>{t('group.detail.loginRequired')}</p>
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
              <div className="group-detail-error" role="alert" data-testid="group-detail-error">
                <p>{pageError}</p>
                <div className="group-detail-error-actions">
                  {myGroups.length > 1 && (
                    <button
                      type="button"
                      className="secondary-action-btn"
                      onClick={() => setIsGroupPickerOpen(true)}
                    >
                      {t('group.detail.openPicker')}
                    </button>
                  )}
                  <button
                    type="button"
                    className="secondary-action-btn"
                    onClick={() => navigate('/groups/create')}
                  >
                    {t('group.detail.createGroup')}
                  </button>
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
          ) : visibleGroupDetail ? (
            <>
              <div className="group-outside-header">
                <h1 className="group-name-title" data-testid="group-detail-name">
                  {visibleGroupDetail.name}
                </h1>
                {visibilitySentence && (
                  <p
                    className="group-visibility-text"
                    data-testid="group-detail-visibility"
                  >
                    {visibilitySentence}
                  </p>
                )}
              </div>

              <div className="group-detail-card">
                <div className="group-detail-content" data-testid="group-detail-content">
                  <section
                    className="group-info-section"
                    aria-label={t('group.detail.descriptionSectionAria')}
                  >
                    <div className="group-description-box">
                      {visibleGroupDetail.description && visibleGroupDetail.description.trim() ? (
                        <p className="group-description-text" data-testid="group-detail-description">
                          {visibleGroupDetail.description}
                        </p>
                      ) : (
                        <p className="group-description-empty" data-testid="group-detail-no-description">
                          {t('group.detail.noDescription')}
                        </p>
                      )}
                    </div>
                  </section>

                  <hr className="group-detail-divider" />

                  <section className="group-members-section" aria-labelledby="group-members-heading">
                    <div className="group-members-header">
                      <h2 id="group-members-heading">{t('group.detail.membersHeading')}</h2>
                      {members && (
                        <span className="members-count-badge" data-testid="group-members-count">
                          {sortedMembers.length}
                        </span>
                      )}
                    </div>

                    {!members ? (
                      <p className="group-members-restricted" data-testid="group-members-restricted">
                        {t('group.detail.membersRestricted')}
                      </p>
                    ) : sortedMembers.length === 0 ? (
                      <p className="group-members-empty">{t('group.detail.noMembers')}</p>
                    ) : (
                      <ul className="group-members-list" data-testid="group-members-list">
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
                              data-testid="group-member-item"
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
              </div>
            </>
          ) : null}
        </div>
      </main>

      {user && isGroupPickerOpen && (
        <div
          className="modal-overlay group-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="group-picker-title"
          data-testid="group-picker-modal"
        >
          <div className="group-modal-card">
            <div className="group-modal-header">
              <h3 id="group-picker-title">{t('group.detail.pickerTitle')}</h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label={t('common.closeModal')}
                onClick={handleCloseGroupPicker}
              >
                ×
              </button>
            </div>

            <p className="group-modal-subtitle">{t('group.detail.pickerSubtitle')}</p>

            <ul className="group-picker-list" data-testid="group-picker-list">
              {myGroups.map((group) => {
                const id = getGroupId(group);
                const role = group?.myRole ?? group?.role;

                return (
                  <li key={id ?? group.name}>
                    <button
                      type="button"
                      className="group-picker-item"
                      onClick={() => handleSelectGroupFromModal(group)}
                      data-testid={`select-group-${id}`}
                    >
                      <span className="group-picker-name">{group.name}</span>
                      {role && (
                        <span className="group-picker-role">{formatRoleLabel(role)}</span>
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
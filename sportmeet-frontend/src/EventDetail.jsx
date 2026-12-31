import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { currentUser, login, logout } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import {
  fetchAccessibleEvents,
  fetchEventDetail,
  formatEventDateTime,
  normalizeAuthorName,
  normalizeEventGroupId,
  normalizeEventId,
  normalizeEventStatus,
  normalizeEventTitle,
} from './eventDetailUtils';
import './Dashboard.css';
import './GroupDetail.css';
import './EventDetail.css';

const STATUS_KEYS = {
  PLANNED: 'event.detail.status.PLANNED',
  CANCELLED: 'event.detail.status.CANCELLED',
  COMPLETED: 'event.detail.status.COMPLETED',
};

function normalizeGroups(payload) {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.content)) return payload.content;
  if (Array.isArray(payload?.items)) return payload.items;
  if (Array.isArray(payload?.groups)) return payload.groups;
  return [];
}

async function fetchGroupNameById(groupId) {
  if (!groupId) return null;
  try {
    const res = await fetch(`/api/v1/groups/${encodeURIComponent(groupId)}`, {
      method: 'GET',
      credentials: 'include',
      cache: 'no-store',
    });
    if (!res.ok) return null;
    const data = await res.json().catch(() => null);
    return data?.name || data?.title || null;
  } catch {
    return null;
  }
}

export default function EventDetail({
  user: initialUser = null,
  error: navbarError = null,
  openPickerOnStart = false,
  handleLogout,
}) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const params = useParams();

  const routeGroupId = params?.groupId ?? null;
  const routeEventId = params?.eventId ?? null;

  const [user, setUser] = useState(initialUser);
  const [authLoading, setAuthLoading] = useState(!initialUser);
  const [authError, setAuthError] = useState(navbarError || '');
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  const [eventDetail, setEventDetail] = useState(null);
  const [resolvedGroupName, setResolvedGroupName] = useState('');
  const [accessibleEvents, setAccessibleEvents] = useState([]);
  const [isEventPickerOpen, setIsEventPickerOpen] = useState(false);

  const [loading, setLoading] = useState(false);
  const [pageError, setPageError] = useState('');
  const [errorStatus, setErrorStatus] = useState(null);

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

  async function handleEventLogout() {
    try {
      await logout();
      setUser(null);
      setEventDetail(null);
      setResolvedGroupName('');
      setAccessibleEvents([]);
      setIsEventPickerOpen(false);
      setPageError('');
      setErrorStatus(null);
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      console.error('Failed to sign out:', err);
      setAuthError(err?.message || 'Failed to sign out.');
    }
  }

  const executeLoadDetail = useCallback(
    async (targetGroupId, targetEventId, knownEventsList = [], isCancelled = () => false) => {
      if (!targetEventId) return;

      let resolvedGroupId = targetGroupId;
      let fallbackGroupName = '';

      if (!resolvedGroupId) {
        const known = knownEventsList.find(
          (ev) => String(normalizeEventId(ev)) === String(targetEventId)
        );
        resolvedGroupId = known ? normalizeEventGroupId(known) : null;
        fallbackGroupName = known?.groupName || known?.group?.name || '';
      }

      if (!resolvedGroupId) {
        if (!isCancelled()) {
          setEventDetail(null);
          setResolvedGroupName('');
          setErrorStatus(404);
          setPageError(t('event.detail.error.404'));
        }
        return;
      }

      if (!isCancelled()) {
        setLoading(true);
        setPageError('');
        setErrorStatus(null);
      }

      try {
        const detail = await fetchEventDetail(resolvedGroupId, targetEventId, t);
        if (isCancelled()) return;

        const directGroupName =
          detail?.groupName || detail?.group?.name || fallbackGroupName || '';
        const fetchedName = directGroupName || (await fetchGroupNameById(resolvedGroupId));
        if (isCancelled()) return;

        setEventDetail(detail);
        setResolvedGroupName(
          fetchedName || `${t('event.create.groupFallbackPrefix')} #${resolvedGroupId}`
        );
      } catch (err) {
        console.error('Failed to load event detail:', err);
        if (isCancelled()) return;
        setEventDetail(null);
        setResolvedGroupName('');
        setErrorStatus(err?.status ?? null);
        setPageError(err?.message || t('common.unexpectedError'));
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [t]
  );

  const executeLoadMyEvents = useCallback(
    async (forceModal = false, isCancelled = () => false) => {
      if (!user) {
        setIsLoginOpen(true);
        return;
      }

      if (!isCancelled()) {
        setLoading(true);
        setPageError('');
        setErrorStatus(null);
      }

      try {
        let userGroups = [];
        try {
          const grpRes = await fetch('/api/v1/users/me/groups?page=0&size=100', {
            method: 'GET',
            credentials: 'include',
            cache: 'no-store',
          });
          if (grpRes.ok) {
            userGroups = normalizeGroups(await grpRes.json().catch(() => null));
          }
        } catch {
          // Pokračujeme i bez seznamu skupin
        }

        const events = await fetchAccessibleEvents(userGroups);
        if (isCancelled()) return;
        setAccessibleEvents(events);

        if (events.length === 0) {
          setIsEventPickerOpen(false);
          if (!routeEventId) {
            setEventDetail(null);
            setPageError(t('event.detail.noEvents'));
          }
          return;
        }

        if (events.length === 1 && !forceModal && !routeEventId) {
          const only = events[0];
          const eId = normalizeEventId(only);
          const gId = normalizeEventGroupId(only);
          setIsEventPickerOpen(false);
          if (gId && eId) {
            navigate(`/groups/${gId}/events/${eId}`, { replace: true });
            await executeLoadDetail(gId, eId, events, isCancelled);
          }
          return;
        }

        setIsEventPickerOpen(true);
      } catch (err) {
        console.error('Failed to load accessible events:', err);
        if (isCancelled()) return;
        setPageError(err?.message || t('common.unexpectedError'));
      } finally {
        if (!isCancelled()) {
          setLoading(false);
        }
      }
    },
    [user, routeEventId, navigate, executeLoadDetail, t]
  );

  useEffect(() => {
    if (authLoading || !user) return;

    let cancelled = false;
    const isCancelled = () => cancelled;

    Promise.resolve().then(() => {
      if (cancelled) return;
      if (routeEventId && !openPickerOnStart) {
        executeLoadDetail(routeGroupId, routeEventId, [], isCancelled);
      } else {
        executeLoadMyEvents(false, isCancelled);
      }
    });

    return () => {
      cancelled = true;
    };
  }, [
    authLoading,
    user,
    routeGroupId,
    routeEventId,
    openPickerOnStart,
    executeLoadDetail,
    executeLoadMyEvents,
  ]);

  const handleSelectEventFromModal = async (ev) => {
    const eId = normalizeEventId(ev);
    const gId = normalizeEventGroupId(ev);
    if (!eId) return;

    setIsEventPickerOpen(false);
    if (gId) {
      navigate(`/groups/${gId}/events/${eId}`);
      await executeLoadDetail(gId, eId, accessibleEvents);
    }
  };

  const handleCloseEventPicker = () => {
    setIsEventPickerOpen(false);
    if (!eventDetail && !pageError) {
      navigate('/');
    }
  };

  const visibleDetail = user ? eventDetail : null;
  const activeGroupId =
    routeGroupId || (visibleDetail ? normalizeEventGroupId(visibleDetail) : null);
  const activeEventId =
    routeEventId || (visibleDetail ? normalizeEventId(visibleDetail) : null);

  const pageActions = useMemo(() => {
    const actions = [
      {
        id: 'my-events',
        label: t('event.detail.myEventsBtn'),
        testId: 'detail-my-events-btn',
        disabled: loading,
        onClick: () => executeLoadMyEvents(true),
      },
    ];

    if (visibleDetail && activeGroupId) {
      actions.push({
        id: 'back-to-group',
        label: t('event.detail.backToGroup'),
        testId: 'detail-back-to-group-btn',
        disabled: loading,
        onClick: () => navigate(`/groups/${activeGroupId}`),
      });

      actions.push({
        id: 'reload-event',
        label: t('event.detail.reloadBtn'),
        testId: 'detail-reload-btn',
        disabled: loading || !activeEventId,
        onClick: () => activeEventId && executeLoadDetail(activeGroupId, activeEventId, accessibleEvents),
      });
    }

    return actions;
  }, [
    t,
    loading,
    visibleDetail,
    activeGroupId,
    activeEventId,
    accessibleEvents,
    executeLoadMyEvents,
    executeLoadDetail,
    navigate,
  ]);

  const statusCode = visibleDetail ? normalizeEventStatus(visibleDetail) : null;
  const statusLabel = statusCode
    ? STATUS_KEYS[statusCode]
      ? t(STATUS_KEYS[statusCode])
      : statusCode
    : null;

  const capacityLimit = visibleDetail?.capacityLimit;
  const hasNumericCapacity =
    typeof capacityLimit === 'number' && Number.isFinite(capacityLimit);

  const authorName = visibleDetail
    ? normalizeAuthorName(visibleDetail, t('event.detail.authorFallback'))
    : '';

  const groupDisplayName =
    resolvedGroupName ||
    visibleDetail?.groupName ||
    visibleDetail?.group?.name ||
    (activeGroupId ? `${t('event.create.groupFallbackPrefix')} #${activeGroupId}` : '');

  const descriptionText =
    typeof visibleDetail?.description === 'string' && visibleDetail.description.trim()
      ? visibleDetail.description
      : null;

  return (
    <div className="dashboard-layout event-detail-layout" data-testid="event-detail-container">
      <Navbar
        user={user}
        error={authError}
        handleLogout={handleEventLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
        pageActions={pageActions}
      />

      <main className="dashboard-main event-detail-main">
        <div className="sportmeet-wrapper event-detail-wrapper">
          {authLoading || loading ? (
            <div className="group-detail-card event-detail-card">
              <div className="group-detail-state" role="status" data-testid="event-detail-loading">
                {t('common.loading')}
              </div>
            </div>
          ) : !user ? (
            <div className="group-detail-card event-detail-card">
              <div className="group-detail-notice" role="status">
                <p>{t('event.detail.loginRequired')}</p>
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
            <div className="group-detail-card event-detail-card">
              <div className="group-detail-error" role="alert" data-testid="event-detail-error">
                <p>{pageError}</p>
                <div className="group-detail-error-actions">
                  {accessibleEvents.length > 0 && (
                    <button
                      type="button"
                      className="secondary-action-btn"
                      onClick={() => setIsEventPickerOpen(true)}
                    >
                      {t('event.detail.myEventsBtn')}
                    </button>
                  )}
                  {activeGroupId && errorStatus !== 404 && errorStatus !== 403 && (
                    <button
                      type="button"
                      className="secondary-action-btn"
                      onClick={() => navigate(`/groups/${activeGroupId}`)}
                    >
                      {t('event.detail.backToGroup')}
                    </button>
                  )}
                  <button
                    type="button"
                    className="secondary-action-btn"
                    onClick={() => navigate('/')}
                  >
                    {t('event.detail.backToOverview')}
                  </button>
                </div>
              </div>
            </div>
          ) : visibleDetail ? (
            <>
              <header className="event-detail-header">
                <span className="event-detail-brand">{t('event.detail.eyebrow')}</span>

                <h1 className="event-detail-title" data-testid="event-detail-title">
                  {normalizeEventTitle(visibleDetail)}
                </h1>

                {statusCode && (
                  <span
                    className={`event-status-badge status-${statusCode.toLowerCase()}`}
                    data-testid="event-detail-status"
                  >
                    {statusLabel}
                  </span>
                )}

                {groupDisplayName && (
                  <p className="event-detail-group-context" data-testid="event-detail-group">
                    <span>{t('event.detail.groupContextLabel')}:</span>{' '}
                    <strong>{groupDisplayName}</strong>
                  </p>
                )}
              </header>

              <div className="group-detail-card event-detail-card">
                <dl className="event-meta-grid" data-testid="event-detail-meta">
                  <div className="event-meta-item">
                    <dt>{t('event.detail.placeLabel')}</dt>
                    <dd data-testid="event-detail-place">{visibleDetail.place || '—'}</dd>
                  </div>

                  <div className="event-meta-item">
                    <dt>{t('event.detail.authorLabel')}</dt>
                    <dd data-testid="event-detail-author">{authorName}</dd>
                  </div>

                  <div className="event-meta-item">
                    <dt>{t('event.detail.startsAtLabel')}</dt>
                    <dd data-testid="event-detail-starts-at">
                      {formatEventDateTime(visibleDetail.startsAt, i18n.language)}
                    </dd>
                  </div>

                  <div className="event-meta-item">
                    <dt>{t('event.detail.endsAtLabel')}</dt>
                    <dd data-testid="event-detail-ends-at">
                      {formatEventDateTime(visibleDetail.endsAt, i18n.language)}
                    </dd>
                  </div>

                  <div className="event-meta-item">
                    <dt>{t('event.detail.deadlineLabel')}</dt>
                    <dd data-testid="event-detail-deadline">
                      {formatEventDateTime(visibleDetail.registrationDeadline, i18n.language)}
                    </dd>
                  </div>

                  <div className="event-meta-item">
                    <dt>{t('event.detail.capacityLabel')}</dt>
                    <dd data-testid="event-detail-capacity">
                      {hasNumericCapacity
                        ? t('event.detail.capacityValue', { count: capacityLimit })
                        : t('event.detail.unlimitedCapacity')}
                    </dd>
                  </div>

                  {visibleDetail.cancelledAt && (
                    <div className="event-meta-item">
                      <dt>{t('event.detail.cancelledAtLabel')}</dt>
                      <dd data-testid="event-detail-cancelled-at">
                        {formatEventDateTime(visibleDetail.cancelledAt, i18n.language)}
                      </dd>
                    </div>
                  )}

                  {visibleDetail.completedAt && (
                    <div className="event-meta-item">
                      <dt>{t('event.detail.completedAtLabel')}</dt>
                      <dd data-testid="event-detail-completed-at">
                        {formatEventDateTime(visibleDetail.completedAt, i18n.language)}
                      </dd>
                    </div>
                  )}
                </dl>

                <hr className="group-detail-divider" />

                <section className="event-description-section" aria-labelledby="event-desc-heading">
                  <h2 id="event-desc-heading">{t('event.detail.descriptionHeading')}</h2>
                  <div className="group-description-box">
                    {descriptionText ? (
                      <p className="group-description-text" data-testid="event-detail-description">
                        {descriptionText}
                      </p>
                    ) : (
                      <p className="group-description-empty" data-testid="event-detail-no-description">
                        {t('event.detail.noDescription')}
                      </p>
                    )}
                  </div>
                </section>
              </div>
            </>
          ) : null}
        </div>
      </main>

      {user && isEventPickerOpen && (
        <div
          className="modal-overlay group-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="event-picker-title"
          data-testid="event-picker-modal"
        >
          <div className="group-modal-card">
            <div className="group-modal-header">
              <h3 id="event-picker-title">{t('event.detail.pickerTitle')}</h3>
              <button
                type="button"
                className="group-modal-close"
                aria-label={t('common.closeModal')}
                onClick={handleCloseEventPicker}
              >
                ×
              </button>
            </div>

            <p className="group-modal-subtitle">{t('event.detail.pickerSubtitle')}</p>

            <ul className="group-picker-list" data-testid="event-picker-list">
              {accessibleEvents.map((ev) => {
                const eId = normalizeEventId(ev);
                const gId = normalizeEventGroupId(ev);
                const title = normalizeEventTitle(ev) || `Akce #${eId}`;
                const st = normalizeEventStatus(ev);

                return (
                  <li key={`${gId ?? 'g'}-${eId ?? title}`}>
                    <button
                      type="button"
                      className="group-picker-item"
                      onClick={() => handleSelectEventFromModal(ev)}
                      data-testid={`select-event-${eId}`}
                    >
                      <div className="event-picker-item-main">
                        <span className="group-picker-name">{title}</span>
                        {ev.startsAt && (
                          <span className="event-picker-submeta">
                            {formatEventDateTime(ev.startsAt, i18n.language)}
                          </span>
                        )}
                      </div>
                      {st && STATUS_KEYS[st] && (
                        <span className="group-picker-role">{t(STATUS_KEYS[st])}</span>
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
          setErrorStatus(null);
          setIsLoginOpen(false);
        }}
      />
    </div>
  );
}
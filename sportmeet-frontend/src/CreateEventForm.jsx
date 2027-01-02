import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { currentUser, logout, login } from './api/auth';
import Navbar from './Navbar';
import LoginForm from './LoginForm';
import {
  buildOffsetDateTimeString,
  INITIAL_EVENT_FORM_DATA,
  MAX_DESCRIPTION_LENGTH,
  MAX_PLACE_LENGTH,
  MAX_TITLE_LENGTH,
  parseCapacityLimit,
  validateEventForm,
} from './eventFormUtils';
import { normalizeEventId, recordKnownEvent } from './eventDetailUtils';
import './CreateEventForm.css';

const ALLOWED_CREATOR_ROLES = new Set(['OWNER', 'SECONDARY_OWNER']);

const ROLE_KEYS = {
  OWNER: 'group.role.OWNER',
  SECONDARY_OWNER: 'group.role.SECONDARY_OWNER',
  MEMBER: 'group.role.MEMBER',
};

const DEFAULT_NO_PERMISSION_MESSAGE =
  'Pro založení akce musíte být hlavním (OWNER) nebo sekundárním vlastníkem (SECONDARY_OWNER) platné sportovní skupiny.';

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
  return (
    group?.myRole ??
    group?.currentUserRole ??
    group?.userRole ??
    group?.membershipRole ??
    group?.role ??
    null
  );
}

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

function canUserCreateInGroup(group, user) {
  if (!group || !user) return false;

  if (group.valid === false || group.isValid === false || group.status === 'INVALID') {
    return false;
  }

  const role = getGroupRole(group);
  if (!role || !ALLOWED_CREATOR_ROLES.has(String(role).toUpperCase())) {
    return false;
  }

  if (group.membershipActive === false || group.activeMembership === false) {
    return false;
  }

  return true;
}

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

async function createEvent(groupId, formData) {
  const csrfHeaders = await getCsrfHeaders();

  const trimmedDescription = (formData.description ?? '').trim();
  const capacityCheck = parseCapacityLimit(formData.capacityLimit);

  const payload = {
    title: formData.title.trim(),
    description: trimmedDescription.length > 0 ? trimmedDescription : null,
    place: formData.place.trim(),
    startsAt: buildOffsetDateTimeString(formData.startsAtDate, formData.startsAtTime),
    endsAt: buildOffsetDateTimeString(formData.endsAtDate, formData.endsAtTime),
    registrationDeadline: buildOffsetDateTimeString(
      formData.deadlineDate,
      formData.deadlineTime
    ),
    capacityLimit: capacityCheck.value,
  };

  const response = await fetch(`/api/v1/groups/${encodeURIComponent(groupId)}/events`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...csrfHeaders,
    },
    credentials: 'include',
    body: JSON.stringify(payload),
  });

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    const message =
      data?.detail ||
      data?.message ||
      data?.error ||
      `Failed to create event (HTTP ${response.status}).`;
    throw new Error(message);
  }

  return data;
}

export default function CreateEventForm({
  user: initialUser = null,
  error: navbarError = null,
  groups: propGroups = null,
  groupId: propGroupId = null,
  openPickerOnStart = true,
  handleLogout,
  onCancel,
  onEventCreated,
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const params = useParams();

  const hasPropGroups = Array.isArray(propGroups);
  const targetGroupId = propGroupId ?? params?.groupId ?? null;

  const [user, setUser] = useState(initialUser);
  const [authLoading, setAuthLoading] = useState(!initialUser);
  const [authError, setAuthError] = useState(navbarError || '');
  const [fetchedGroups, setFetchedGroups] = useState([]);
  const [groupsError, setGroupsError] = useState('');
  const [fetchingGroups, setFetchingGroups] = useState(!hasPropGroups && Boolean(initialUser));
  const [pickerDismissed, setPickerDismissed] = useState(false);
  const [pickerOpenedManually, setPickerOpenedManually] = useState(false);

  const groups = useMemo(() => {
    if (!user) return [];
    return hasPropGroups ? propGroups : fetchedGroups;
  }, [user, hasPropGroups, propGroups, fetchedGroups]);

  const loadingContext = authLoading || (Boolean(user) && !hasPropGroups && fetchingGroups);

  const [selectedGroupId, setSelectedGroupId] = useState(
    targetGroupId ? String(targetGroupId) : ''
  );
  const [formData, setFormData] = useState(INITIAL_EVENT_FORM_DATA);
  const [touched, setTouched] = useState({});
  const [pending, setPending] = useState(false);
  const [submitError, setSubmitError] = useState('');
  const [createdEvent, setCreatedEvent] = useState(null);
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  const formatRoleLabel = useCallback(
    (role) => {
      if (!role) return null;
      return ROLE_KEYS[role] ? t(ROLE_KEYS[role]) : role;
    },
    [t]
  );

  const noPermissionMessage = useMemo(() => {
    const translated = t('event.create.noPermissionForGroup');
    if (!translated || translated === 'event.create.noPermissionForGroup') {
      return DEFAULT_NO_PERMISSION_MESSAGE;
    }
    return translated;
  }, [t]);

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

  useEffect(() => {
    if (authLoading || !user || hasPropGroups) {
      return;
    }

    let active = true;

    Promise.resolve().then(() => {
      if (!active) return;
      setFetchingGroups(true);
      setGroupsError('');

      return fetchMyGroups()
        .then((loadedGroups) => {
          if (active) {
            setFetchedGroups(loadedGroups);
          }
        })
        .catch((err) => {
          console.error('Failed to load user groups:', err);
          if (active) {
            setGroupsError(err?.message || t('common.unexpectedError'));
          }
        })
        .finally(() => {
          if (active) {
            setFetchingGroups(false);
          }
        });
    });

    return () => {
      active = false;
    };
  }, [authLoading, user, hasPropGroups, t]);

  const eligibleGroups = useMemo(
    () => groups.filter((g) => canUserCreateInGroup(g, user)),
    [groups, user]
  );

  const hasAnyEligibleGroup = eligibleGroups.length > 0;

  const isGroupPickerOpen = Boolean(
    user &&
      !loadingContext &&
      !groupsError &&
      hasAnyEligibleGroup &&
      (pickerOpenedManually || (!pickerDismissed && openPickerOnStart && !targetGroupId))
  );

  const effectiveSelectedGroupId = useMemo(() => {
    if (selectedGroupId) {
      return String(selectedGroupId);
    }
    const first = eligibleGroups[0];
    const firstId = getGroupId(first);
    return firstId !== undefined && firstId !== null ? String(firstId) : '';
  }, [selectedGroupId, eligibleGroups]);

  const activeGroup = useMemo(() => {
    if (targetGroupId) {
      return (
        groups.find((g) => String(getGroupId(g)) === String(targetGroupId)) || null
      );
    }
    if (effectiveSelectedGroupId) {
      return (
        groups.find((g) => String(getGroupId(g)) === String(effectiveSelectedGroupId)) ||
        null
      );
    }
    return null;
  }, [targetGroupId, effectiveSelectedGroupId, groups]);

  const resolvedGroupId = getGroupId(activeGroup) ?? targetGroupId ?? null;

  const hasPermissionInTargetGroup = Boolean(
    user &&
      resolvedGroupId &&
      (activeGroup ? canUserCreateInGroup(activeGroup, user) : false)
  );

  const showStandaloneNoPermissionPage = Boolean(
    user && !loadingContext && !groupsError && !hasAnyEligibleGroup
  );

  const isDirty = useMemo(
    () =>
      Object.values(formData).some(
        (val) => typeof val === 'string' && val.trim().length > 0
      ),
    [formData]
  );

  const fieldErrors = useMemo(() => validateEventForm(formData, t), [formData, t]);
  const hasValidationErrors = Object.keys(fieldErrors).length > 0;

  async function handleEventLogout() {
    try {
      await logout();
      setUser(null);
      setFetchedGroups([]);
      setSelectedGroupId('');
      setPickerDismissed(false);
      setPickerOpenedManually(false);
      setGroupsError('');
      setAuthError('');
      if (typeof handleLogout === 'function') {
        handleLogout();
      }
    } catch (err) {
      console.error('Failed to sign out:', err);
      setAuthError(err?.message || 'Failed to sign out.');
    }
  }

  const handleCloseGroupPicker = () => {
    setPickerDismissed(true);
    setPickerOpenedManually(false);
  };

  const handleOpenGroupPicker = () => {
    setPickerDismissed(false);
    setPickerOpenedManually(true);
  };

  const handleSelectGroupFromModal = (group) => {
    const id = getGroupId(group);
    if (id !== undefined && id !== null) {
      setSelectedGroupId(String(id));
      setSubmitError('');
    }
    setPickerDismissed(true);
    setPickerOpenedManually(false);
  };

  const handleChange = (e) => {
    const { name, value } = e.target;
    setSubmitError('');
    setFormData((prev) => ({ ...prev, [name]: value }));
  };

  const handleBlur = (e) => {
    const { name } = e.target;
    setTouched((prev) => ({ ...prev, [name]: true }));
  };

  const handleCancel = () => {
    if (isDirty) {
      const confirmed = window.confirm(t('event.create.unsavedChangesConfirm'));
      if (!confirmed) {
        return;
      }
    }

    if (typeof onCancel === 'function') {
      onCancel();
      return;
    }

    if (resolvedGroupId) {
      navigate(`/groups/${resolvedGroupId}`);
    } else {
      navigate('/');
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (pending) return;

    setSubmitError('');
    setTouched({
      title: true,
      place: true,
      startsAt: true,
      endsAt: true,
      registrationDeadline: true,
      description: true,
      capacityLimit: true,
    });

    if (!user) {
      setSubmitError(t('event.create.loginRequiredSubmit'));
      return;
    }

    if (!resolvedGroupId || !hasPermissionInTargetGroup) {
      setSubmitError(noPermissionMessage);
      return;
    }

    if (hasValidationErrors) {
      return;
    }

    setPending(true);
    try {
      const result = await createEvent(resolvedGroupId, formData);
      const normalizedCreated = {
        ...(result && typeof result === 'object' ? result : {}),
        id: normalizeEventId(result) ?? null,
        groupId: resolvedGroupId,
        groupName: activeGroupName,
        title: result?.title || formData.title.trim(),
        place: result?.place || formData.place.trim(),
        startsAt:
          result?.startsAt ||
          buildOffsetDateTimeString(formData.startsAtDate, formData.startsAtTime),
        status: result?.status || 'PLANNED',
      };

      recordKnownEvent(normalizedCreated);
      setCreatedEvent(normalizedCreated);

      if (typeof onEventCreated === 'function') {
        onEventCreated(result);
      }
    } catch (err) {
      console.error('Failed to create event:', err);
      setSubmitError(err?.message || t('common.unexpectedError'));
    } finally {
      setPending(false);
    }
  };

  const handleResetForAnother = () => {
    setCreatedEvent(null);
    setTouched({});
    setSubmitError('');
    setFormData(INITIAL_EVENT_FORM_DATA);
  };

  const activeGroupName =
    activeGroup?.name ||
    activeGroup?.title ||
    (resolvedGroupId ? `${t('event.create.groupFallbackPrefix')} #${resolvedGroupId}` : '');

  const pickerGroups = eligibleGroups;
  const createdEventId = createdEvent ? normalizeEventId(createdEvent) : null;

  return (
    <div className="dashboard-layout registration-layout" data-testid="create-event-container">
      <Navbar
        user={user}
        error={authError}
        handleLogout={handleEventLogout}
        onOpenLogin={() => setIsLoginOpen(true)}
      />

      <main className="dashboard-main register-main-content">
        {showStandaloneNoPermissionPage ? (
          <div className="event-no-permission-card" data-testid="event-no-permission-page">
            <div className="event-no-permission-box" role="alert">
              <p className="event-no-permission-text">{noPermissionMessage}</p>
              <button
                type="button"
                className="event-no-permission-back-btn"
                onClick={() => navigate('/')}
                data-testid="no-permission-back-btn"
              >
                {t('common.backToDashboard')}
              </button>
            </div>
          </div>
        ) : (
          <div className="register-card event-create-card">
            {createdEvent ? (
              <div className="group-success-screen" data-testid="event-created-confirmation">
                <div className="group-success-icon" aria-hidden="true">✓</div>
                <h2>{t('event.create.successTitle')}</h2>
                <p className="subtitle">
                  {t('event.create.successDescPrefix')}{' '}
                  <strong>{createdEvent.title || formData.title.trim()}</strong>{' '}
                  {t('event.create.successDescInGroup')}{' '}
                  <strong>{activeGroupName}</strong>{' '}
                  {t('event.create.successDescSuffix')}
                </p>

                {createdEventId && resolvedGroupId && (
                  <button
                    type="button"
                    className="submit-btn"
                    onClick={() =>
                      navigate(`/groups/${resolvedGroupId}/events/${createdEventId}`)
                    }
                    data-testid="go-to-event-detail-btn"
                  >
                    {t('event.create.goToDetail')}
                  </button>
                )}

                <button
                  type="button"
                  className={createdEventId && resolvedGroupId ? 'event-cancel-btn' : 'submit-btn'}
                  onClick={() =>
                    resolvedGroupId ? navigate(`/groups/${resolvedGroupId}`) : navigate('/')
                  }
                  data-testid="go-to-group-after-event-btn"
                >
                  {t('event.create.goToGroup')}
                </button>

                <div className="group-success-secondary-actions">
                  <button
                    type="button"
                    className="group-secondary-link-btn"
                    onClick={handleResetForAnother}
                    data-testid="create-another-event-btn"
                  >
                    {t('event.create.createAnother')}
                  </button>
                </div>
              </div>
            ) : (
              <>
                <p className="event-form-eyebrow">{t('event.create.eyebrow')}</p>
                <h2>{t('event.create.title')}</h2>
                <p className="subtitle">{t('event.create.subtitle')}</p>

                {!user && !authLoading && (
                  <div className="group-auth-notice" role="status">
                    <span>{t('event.create.loginRequiredNotice')}</span>
                    <button
                      type="button"
                      className="group-inline-link-btn"
                      onClick={() => setIsLoginOpen(true)}
                    >
                      {t('common.signIn')}
                    </button>
                  </div>
                )}

                {loadingContext ? (
                  <p className="event-status-text" role="status">
                    {t('common.loading')}
                  </p>
                ) : groupsError ? (
                  <div className="group-auth-notice" role="alert" data-testid="event-groups-error">
                    <span>{groupsError}</span>
                  </div>
                ) : user && !hasPermissionInTargetGroup ? (
                  <div className="group-auth-notice" role="alert" data-testid="event-no-permission-notice">
                    <span>{noPermissionMessage}</span>
                    <button
                      type="button"
                      className="group-inline-link-btn"
                      onClick={() => navigate('/')}
                    >
                      {t('common.backToDashboard')}
                    </button>
                  </div>
                ) : null}

                {submitError && (
                  <p className="field-error event-submit-error" role="alert">
                    {submitError}
                  </p>
                )}

                <form noValidate onSubmit={handleSubmit} data-testid="create-event-form">
                  <div className="event-form-grid">
                    <div className="event-form-col">
                      <div className="form-group event-form-group-group">
                        <label htmlFor="event-group-field">
                          {t('event.create.groupFieldLabel')}
                        </label>
                        <div className="event-group-field-row">
                          <input
                            id="event-group-field"
                            type="text"
                            readOnly
                            value={activeGroupName}
                            placeholder={t('event.create.groupFieldPlaceholder')}
                            disabled={!user || pending}
                            data-testid="input-event-group"
                          />
                          {user && eligibleGroups.length > 0 && (
                            <button
                              type="button"
                              className="event-pick-group-btn"
                              disabled={pending || loadingContext}
                              onClick={handleOpenGroupPicker}
                              data-testid="open-event-group-picker-btn"
                            >
                              {t('event.create.chooseGroupBtn')}
                            </button>
                          )}
                        </div>
                      </div>

                      <div className="form-group event-form-group-title">
                        <label htmlFor="event-title">{t('event.create.titleLabel')}</label>
                        <input
                          id="event-title"
                          type="text"
                          name="title"
                          maxLength={MAX_TITLE_LENGTH}
                          placeholder={t('event.create.titlePlaceholder')}
                          value={formData.title}
                          disabled={!hasPermissionInTargetGroup || pending}
                          onBlur={handleBlur}
                          onChange={handleChange}
                          aria-invalid={Boolean(touched.title && fieldErrors.title)}
                          aria-describedby="event-title-error"
                          data-testid="input-event-title"
                          required
                        />
                        {touched.title && fieldErrors.title && (
                          <small className="field-error" id="event-title-error" role="alert">
                            {fieldErrors.title}
                          </small>
                        )}
                      </div>

                      <div className="form-group event-form-group-place">
                        <label htmlFor="event-place">{t('event.create.placeLabel')}</label>
                        <input
                          id="event-place"
                          type="text"
                          name="place"
                          maxLength={MAX_PLACE_LENGTH}
                          placeholder={t('event.create.placePlaceholder')}
                          value={formData.place}
                          disabled={!hasPermissionInTargetGroup || pending}
                          onBlur={handleBlur}
                          onChange={handleChange}
                          aria-invalid={Boolean(touched.place && fieldErrors.place)}
                          aria-describedby="event-place-error"
                          data-testid="input-event-place"
                          required
                        />
                        {touched.place && fieldErrors.place && (
                          <small className="field-error" id="event-place-error" role="alert">
                            {fieldErrors.place}
                          </small>
                        )}
                      </div>

                      <div className="form-group event-form-group-description">
                        <label htmlFor="event-description">
                          {t('event.create.descriptionLabel')}
                        </label>
                        <textarea
                          id="event-description"
                          name="description"
                          rows={4}
                          maxLength={MAX_DESCRIPTION_LENGTH}
                          placeholder={t('event.create.descriptionPlaceholder')}
                          value={formData.description}
                          disabled={!hasPermissionInTargetGroup || pending}
                          onBlur={handleBlur}
                          onChange={handleChange}
                          aria-invalid={Boolean(touched.description && fieldErrors.description)}
                          aria-describedby="event-description-help event-description-error"
                          data-testid="input-event-description"
                        />
                        <small className="group-field-help" id="event-description-help">
                          {t('event.create.descriptionHelp')}
                        </small>
                        {touched.description && fieldErrors.description && (
                          <small className="field-error" id="event-description-error" role="alert">
                            {fieldErrors.description}
                          </small>
                        )}
                      </div>
                    </div>

                    <div className="event-form-col">
                      <div className="form-group event-form-group-starts">
                        <label htmlFor="event-starts-at-date">
                          {t('event.create.startsAtLabel')}
                        </label>
                        <div className="event-datetime-split">
                          <input
                            id="event-starts-at-date"
                            type="date"
                            name="startsAtDate"
                            value={formData.startsAtDate}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({ ...prev, startsAt: true }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(touched.startsAt && fieldErrors.startsAt)}
                            aria-describedby="event-starts-at-error"
                            data-testid="input-event-starts-at-date"
                            required
                          />
                          <input
                            id="event-starts-at-time"
                            type="text"
                            inputMode="numeric"
                            placeholder="18:00"
                            maxLength={5}
                            name="startsAtTime"
                            aria-label={`${t('event.create.startsAtLabel')} (24h HH:MM)`}
                            value={formData.startsAtTime}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({ ...prev, startsAt: true }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(touched.startsAt && fieldErrors.startsAt)}
                            aria-describedby="event-starts-at-error"
                            data-testid="input-event-starts-at-time"
                            required
                          />
                        </div>
                        {touched.startsAt && fieldErrors.startsAt && (
                          <small className="field-error" id="event-starts-at-error" role="alert">
                            {fieldErrors.startsAt}
                          </small>
                        )}
                      </div>

                      <div className="form-group event-form-group-ends">
                        <label htmlFor="event-ends-at-date">
                          {t('event.create.endsAtLabel')}
                        </label>
                        <div className="event-datetime-split">
                          <input
                            id="event-ends-at-date"
                            type="date"
                            name="endsAtDate"
                            value={formData.endsAtDate}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({ ...prev, endsAt: true }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(touched.endsAt && fieldErrors.endsAt)}
                            aria-describedby="event-ends-at-error"
                            data-testid="input-event-ends-at-date"
                            required
                          />
                          <input
                            id="event-ends-at-time"
                            type="text"
                            inputMode="numeric"
                            placeholder="19:30"
                            maxLength={5}
                            name="endsAtTime"
                            aria-label={`${t('event.create.endsAtLabel')} (24h HH:MM)`}
                            value={formData.endsAtTime}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({ ...prev, endsAt: true }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(touched.endsAt && fieldErrors.endsAt)}
                            aria-describedby="event-ends-at-error"
                            data-testid="input-event-ends-at-time"
                            required
                          />
                        </div>
                        {touched.endsAt && fieldErrors.endsAt && (
                          <small className="field-error" id="event-ends-at-error" role="alert">
                            {fieldErrors.endsAt}
                          </small>
                        )}
                      </div>

                      <div className="form-group event-form-group-deadline">
                        <label htmlFor="event-deadline-date">
                          {t('event.create.deadlineLabel')}
                        </label>
                        <div className="event-datetime-split">
                          <input
                            id="event-deadline-date"
                            type="date"
                            name="deadlineDate"
                            value={formData.deadlineDate}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({
                                ...prev,
                                registrationDeadline: true,
                              }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(
                              touched.registrationDeadline && fieldErrors.registrationDeadline
                            )}
                            aria-describedby="event-deadline-help event-deadline-error"
                            data-testid="input-event-deadline-date"
                            required
                          />
                          <input
                            id="event-deadline-time"
                            type="text"
                            inputMode="numeric"
                            placeholder="18:00"
                            maxLength={5}
                            name="deadlineTime"
                            aria-label={`${t('event.create.deadlineLabel')} (24h HH:MM)`}
                            value={formData.deadlineTime}
                            disabled={!hasPermissionInTargetGroup || pending}
                            onBlur={() =>
                              setTouched((prev) => ({
                                ...prev,
                                registrationDeadline: true,
                              }))
                            }
                            onChange={handleChange}
                            aria-invalid={Boolean(
                              touched.registrationDeadline && fieldErrors.registrationDeadline
                            )}
                            aria-describedby="event-deadline-help event-deadline-error"
                            data-testid="input-event-deadline-time"
                            required
                          />
                        </div>
                        <small className="group-field-help" id="event-deadline-help">
                          {t('event.create.deadlineHelp')}
                        </small>
                        {touched.registrationDeadline && fieldErrors.registrationDeadline && (
                          <small className="field-error" id="event-deadline-error" role="alert">
                            {fieldErrors.registrationDeadline}
                          </small>
                        )}
                      </div>

                      <div className="form-group event-form-group-capacity">
                        <label htmlFor="event-capacity-limit">
                          {t('event.create.capacityLabel')}
                        </label>
                        <input
                          id="event-capacity-limit"
                          type="number"
                          min={1}
                          step={1}
                          inputMode="numeric"
                          name="capacityLimit"
                          placeholder={t('event.create.capacityPlaceholder')}
                          value={formData.capacityLimit}
                          disabled={!hasPermissionInTargetGroup || pending}
                          onBlur={handleBlur}
                          onChange={handleChange}
                          aria-invalid={Boolean(touched.capacityLimit && fieldErrors.capacityLimit)}
                          aria-describedby="event-capacity-help event-capacity-error"
                          data-testid="input-event-capacity"
                        />
                        <small className="group-field-help" id="event-capacity-help">
                          {t('event.create.capacityHelp')}
                        </small>
                        {touched.capacityLimit && fieldErrors.capacityLimit && (
                          <small className="field-error" id="event-capacity-error" role="alert">
                            {fieldErrors.capacityLimit}
                          </small>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="event-form-actions">
                    <button
                      type="submit"
                      className="submit-btn"
                      disabled={pending || !user || !hasPermissionInTargetGroup}
                      data-testid="submit-create-event-btn"
                    >
                      {pending ? t('event.create.submitting') : t('event.create.submit')}
                    </button>

                    <button
                      type="button"
                      className="event-cancel-btn"
                      disabled={pending}
                      onClick={handleCancel}
                      data-testid="cancel-create-event-btn"
                    >
                      {t('common.cancel')}
                    </button>
                  </div>
                </form>

                <div className="login-link">
                  <button
                    type="button"
                    onClick={() => navigate('/')}
                    data-testid="back-to-dashboard-event-btn"
                  >
                    {t('common.backToDashboard')}
                  </button>
                </div>
              </>
            )}
          </div>
        )}
      </main>

      {isGroupPickerOpen && pickerGroups.length > 0 && (
        <div
          className="modal-overlay group-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="event-group-picker-title"
          data-testid="event-group-picker-modal"
        >
          <div className="group-modal-card">
            <div className="group-modal-header">
              <h3 id="event-group-picker-title">{t('group.detail.pickerTitle')}</h3>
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

            <ul className="group-picker-list" data-testid="event-group-picker-list">
              {pickerGroups.map((group) => {
                const id = getGroupId(group);
                const role = getGroupRole(group);

                return (
                  <li key={id ?? group.name}>
                    <button
                      type="button"
                      className="group-picker-item"
                      onClick={() => handleSelectGroupFromModal(group)}
                      data-testid={`select-event-group-${id}`}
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
          setSubmitError('');
          setPickerDismissed(false);
          setPickerOpenedManually(false);
          setIsLoginOpen(false);
          if (!hasPropGroups) {
            setFetchingGroups(true);
            setGroupsError('');
            try {
              const loadedGroups = await fetchMyGroups();
              setFetchedGroups(loadedGroups);
            } catch (err) {
              setGroupsError(err?.message || t('common.unexpectedError'));
            } finally {
              setFetchingGroups(false);
            }
          }
        }}
      />
    </div>
  );
}
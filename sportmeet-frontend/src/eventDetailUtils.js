const SESSION_EVENTS_KEY = 'sportmeet_known_events_v1';

export function normalizeEventId(event) {
  return event?.id ?? event?.eventId ?? null;
}

export function normalizeEventGroupId(event) {
  return (
    event?.groupId ??
    event?.group?.id ??
    event?.group?.groupId ??
    null
  );
}

export function normalizeEventTitle(event) {
  return event?.title ?? event?.name ?? '';
}

export function normalizeEventStatus(event) {
  const raw = event?.status ?? event?.eventStatus ?? 'PLANNED';
  return String(raw).toUpperCase();
}

export function normalizeAuthorName(event, fallbackLabel) {
  const author = event?.author ?? event?.createdBy ?? null;
  if (typeof author === 'string' && author.trim()) {
    return author.trim();
  }
  const name =
    author?.displayName ??
    author?.fullName ??
    author?.name ??
    event?.authorDisplayName ??
    event?.authorName ??
    null;

  if (typeof name === 'string' && name.trim()) {
    return name.trim();
  }
  return fallbackLabel;
}

export function formatEventDateTime(isoString, locale = 'cs-CZ') {
  if (!isoString) return '—';
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return String(isoString);
  }
  return new Intl.DateTimeFormat(locale || 'cs-CZ', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date);
}

export function recordKnownEvent(event) {
  const eventId = normalizeEventId(event);
  const groupId = normalizeEventGroupId(event);
  if (!eventId || !groupId) return;

  try {
    const raw = window.sessionStorage.getItem(SESSION_EVENTS_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    const list = Array.isArray(parsed) ? parsed : [];

    const entry = {
      id: eventId,
      groupId,
      title: normalizeEventTitle(event) || `Akce #${eventId}`,
      groupName: event?.groupName ?? event?.group?.name ?? null,
      startsAt: event?.startsAt ?? null,
      status: normalizeEventStatus(event),
    };

    const filtered = list.filter(
      (item) => !(String(item.id) === String(eventId) && String(item.groupId) === String(groupId))
    );
    window.sessionStorage.setItem(SESSION_EVENTS_KEY, JSON.stringify([entry, ...filtered]));
  } catch {
    // Ignorujeme nedostupný sessionStorage
  }
}

export function getKnownSessionEvents() {
  try {
    const raw = window.sessionStorage.getItem(SESSION_EVENTS_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function extractList(payload) {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.content)) return payload.content;
  if (Array.isArray(payload?.items)) return payload.items;
  if (Array.isArray(payload?.events)) return payload.events;
  return [];
}

/**
 * Načte detail konkrétní akce v kontextu skupiny.
 */
export async function fetchEventDetail(groupId, eventId, t) {
  const response = await fetch(
    `/api/v1/groups/${encodeURIComponent(groupId)}/events/${encodeURIComponent(eventId)}`,
    {
      method: 'GET',
      credentials: 'include',
      cache: 'no-store',
    }
  );

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    if (response.status === 401) {
      const err = new Error(data?.detail || t('event.detail.error.401'));
      err.status = 401;
      throw err;
    }
    if (response.status === 403) {
      const err = new Error(data?.detail || t('event.detail.error.403'));
      err.status = 403;
      throw err;
    }
    if (response.status === 404) {
      const err = new Error(data?.detail || t('event.detail.error.404'));
      err.status = 404;
      throw err;
    }
    const err = new Error(
      data?.detail ||
        data?.message ||
        (response.status >= 500
          ? t('event.detail.error.5xx')
          : `Failed to load event detail (HTTP ${response.status}).`)
    );
    err.status = response.status;
    throw err;
  }

  recordKnownEvent(data);
  return data;
}

/**
 * Načte dostupné akce uživatele pro akci "Moje akce".
 * Využívá seznamový endpoint, pokud je na backendu dostupný, a slučuje
 * se záznamy známými v aktuální relaci.
 */
export async function fetchAccessibleEvents(userGroups = []) {
  const merged = new Map();

  for (const item of getKnownSessionEvents()) {
    const eId = normalizeEventId(item);
    const gId = normalizeEventGroupId(item);
    if (eId && gId) {
      merged.set(`${gId}:${eId}`, item);
    }
  }

  // Pokus o uživatelský seznamový endpoint, pokud je implementován
  try {
    const res = await fetch('/api/v1/users/me/events?page=0&size=100', {
      method: 'GET',
      credentials: 'include',
      cache: 'no-store',
    });
    if (res.ok) {
      const payload = await res.json().catch(() => null);
      for (const ev of extractList(payload)) {
        const eId = normalizeEventId(ev);
        const gId = normalizeEventGroupId(ev);
        if (eId && gId) {
          merged.set(`${gId}:${eId}`, {
            ...ev,
            id: eId,
            groupId: gId,
            title: normalizeEventTitle(ev) || `Akce #${eId}`,
          });
        }
      }
    }
  } catch {
    // Endpoint nemusí být v aktuálním inkrementu ještě nasazen
  }

  // Případný pokus o načtení akcí za skupiny uživatele
  for (const grp of userGroups) {
    const gId = grp?.id ?? grp?.groupId ?? null;
    if (!gId) continue;
    try {
      const res = await fetch(
        `/api/v1/groups/${encodeURIComponent(gId)}/events?page=0&size=50`,
        {
          method: 'GET',
          credentials: 'include',
          cache: 'no-store',
        }
      );
      if (res.ok) {
        const payload = await res.json().catch(() => null);
        for (const ev of extractList(payload)) {
          const eId = normalizeEventId(ev);
          const resolvedGId = normalizeEventGroupId(ev) ?? gId;
          if (eId && resolvedGId) {
            merged.set(`${resolvedGId}:${eId}`, {
              ...ev,
              id: eId,
              groupId: resolvedGId,
              groupName: ev?.groupName ?? grp?.name ?? grp?.title ?? null,
              title: normalizeEventTitle(ev) || `Akce #${eId}`,
            });
          }
        }
      }
    } catch {
      // Ignorujeme chybu u dílčí skupiny
    }
  }

  return Array.from(merged.values());
}
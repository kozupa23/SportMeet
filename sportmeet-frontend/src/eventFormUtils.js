export const MAX_TITLE_LENGTH = 150;
export const MAX_PLACE_LENGTH = 255;
export const MAX_DESCRIPTION_LENGTH = 2000;

export const INITIAL_EVENT_FORM_DATA = {
  title: '',
  place: '',
  startsAtDate: '',
  startsAtTime: '',
  endsAtDate: '',
  endsAtTime: '',
  deadlineDate: '',
  deadlineTime: '',
  description: '',
  capacityLimit: '',
};

// Ověří 24h čas ve formátu HH:MM (00:00–23:59) a vrátí normalizované "HH:MM" nebo null
export function normalize24HourTime(rawTime) {
  if (!rawTime || typeof rawTime !== 'string') {
    return null;
  }

  const trimmed = rawTime.trim();
  const match = /^([01]?\d|2[0-3]):([0-5]\d)$/.exec(trimmed);
  if (!match) {
    return null;
  }

  const hh = match[1].padStart(2, '0');
  const mm = match[2];
  return `${hh}:${mm}`;
}

// Spojí datum (YYYY-MM-DD) a 24h čas (HH:MM) na ISO řetězec s časovým posunem (OffsetDateTime)
export function buildOffsetDateTimeString(dateValue, timeValue) {
  if (!dateValue || typeof dateValue !== 'string') {
    return null;
  }

  const normalizedTime = normalize24HourTime(timeValue);
  if (!normalizedTime) {
    return null;
  }

  const dateMatch = /^(\d{4})-(\d{2})-(\d{2})$/.exec(dateValue.trim());
  if (!dateMatch) {
    return null;
  }

  const year = Number(dateMatch[1]);
  const month = Number(dateMatch[2]);
  const day = Number(dateMatch[3]);
  const [hour, minute] = normalizedTime.split(':').map(Number);

  const dateObj = new Date(year, month - 1, day, hour, minute, 0, 0);
  if (
    Number.isNaN(dateObj.getTime()) ||
    dateObj.getFullYear() !== year ||
    dateObj.getMonth() !== month - 1 ||
    dateObj.getDate() !== day ||
    dateObj.getHours() !== hour ||
    dateObj.getMinutes() !== minute
  ) {
    return null;
  }

  const offsetMinutes = -dateObj.getTimezoneOffset();
  const sign = offsetMinutes >= 0 ? '+' : '-';
  const absMinutes = Math.abs(offsetMinutes);
  const offsetHoursStr = String(Math.floor(absMinutes / 60)).padStart(2, '0');
  const offsetMinsStr = String(absMinutes % 60).padStart(2, '0');

  const yyyy = String(year).padStart(4, '0');
  const mm = String(month).padStart(2, '0');
  const dd = String(day).padStart(2, '0');
  const hh = String(hour).padStart(2, '0');
  const min = String(minute).padStart(2, '0');

  return `${yyyy}-${mm}-${dd}T${hh}:${min}:00${sign}${offsetHoursStr}:${offsetMinsStr}`;
}

// Parsuje kladné celé číslo pro kapacitu; prázdný řetězec vrací null (bez limitu)
export function parseCapacityLimit(rawCapacity) {
  if (rawCapacity === null || rawCapacity === undefined) {
    return { value: null, error: null };
  }

  const str = String(rawCapacity).trim();
  if (str === '') {
    return { value: null, error: null };
  }

  if (!/^[1-9]\d*$/.test(str)) {
    return { value: null, error: 'INVALID_CAPACITY' };
  }

  const parsed = Number(str);
  if (!Number.isSafeInteger(parsed) || parsed <= 0) {
    return { value: null, error: 'INVALID_CAPACITY' };
  }

  return { value: parsed, error: null };
}

// Validuje všechna pole formuláře jednorázové sportovní akce
export function validateEventForm(formData, t) {
  const errors = {};

  const trimmedTitle = (formData.title ?? '').trim();
  if (!trimmedTitle) {
    errors.title = t('event.create.titleRequired');
  } else if (trimmedTitle.length > MAX_TITLE_LENGTH) {
    errors.title = t('event.create.titleMaxLength', { max: MAX_TITLE_LENGTH });
  }

  const trimmedPlace = (formData.place ?? '').trim();
  if (!trimmedPlace) {
    errors.place = t('event.create.placeRequired');
  } else if (trimmedPlace.length > MAX_PLACE_LENGTH) {
    errors.place = t('event.create.placeMaxLength', { max: MAX_PLACE_LENGTH });
  }

  const trimmedDescription = (formData.description ?? '').trim();
  if (trimmedDescription.length > MAX_DESCRIPTION_LENGTH) {
    errors.description = t('event.create.descriptionMaxLength', {
      max: MAX_DESCRIPTION_LENGTH,
    });
  }

  const startsAtIso = buildOffsetDateTimeString(
    formData.startsAtDate,
    formData.startsAtTime
  );
  const endsAtIso = buildOffsetDateTimeString(
    formData.endsAtDate,
    formData.endsAtTime
  );
  const deadlineIso = buildOffsetDateTimeString(
    formData.deadlineDate,
    formData.deadlineTime
  );

  const startsAtMs = startsAtIso ? Date.parse(startsAtIso) : NaN;
  const endsAtMs = endsAtIso ? Date.parse(endsAtIso) : NaN;
  const deadlineMs = deadlineIso ? Date.parse(deadlineIso) : NaN;

  if (!formData.startsAtDate || !formData.startsAtTime || Number.isNaN(startsAtMs)) {
    errors.startsAt = t('event.create.startsAtInvalid');
  }

  if (!formData.endsAtDate || !formData.endsAtTime || Number.isNaN(endsAtMs)) {
    errors.endsAt = t('event.create.endsAtInvalid');
  } else if (!Number.isNaN(startsAtMs) && endsAtMs <= startsAtMs) {
    errors.endsAt = t('event.create.endsAtAfterStart');
  }

  if (!formData.deadlineDate || !formData.deadlineTime || Number.isNaN(deadlineMs)) {
    errors.registrationDeadline = t('event.create.deadlineInvalid');
  } else if (!Number.isNaN(startsAtMs) && deadlineMs >= startsAtMs) {
    errors.registrationDeadline = t('event.create.deadlineBeforeStart');
  }

  const capacityCheck = parseCapacityLimit(formData.capacityLimit);
  if (capacityCheck.error) {
    errors.capacityLimit = t('event.create.capacityInvalid');
  }

  return errors;
}
export class CreateEventPage {
  constructor(page) {
    this.page = page;

    this.eventsNavTrigger = page.getByTestId('navbar-events-trigger');
    this.oneTimeEventMenuItem = page.getByTestId('event-menu-item-create-one-time');

    this.groupPickerModal = page.getByTestId('event-group-picker-modal');
    this.openGroupPickerBtn = page.getByTestId('open-event-group-picker-btn');
    this.groupInput = page.getByTestId('input-event-group');

    this.form = page.getByTestId('create-event-form');
    this.titleInput = page.getByTestId('input-event-title');
    this.placeInput = page.getByTestId('input-event-place');
    this.startsAtDateInput = page.getByTestId('input-event-starts-at-date');
    this.startsAtTimeInput = page.getByTestId('input-event-starts-at-time');
    this.endsAtDateInput = page.getByTestId('input-event-ends-at-date');
    this.endsAtTimeInput = page.getByTestId('input-event-ends-at-time');
    this.deadlineDateInput = page.getByTestId('input-event-deadline-date');
    this.deadlineTimeInput = page.getByTestId('input-event-deadline-time');
    this.capacityInput = page.getByTestId('input-event-capacity');
    this.descriptionInput = page.getByTestId('input-event-description');

    this.submitBtn = page.getByTestId('submit-create-event-btn');
    this.cancelBtn = page.getByTestId('cancel-create-event-btn');
    this.confirmationBox = page.getByTestId('event-created-confirmation');
    this.noPermissionNotice = page.getByTestId('event-no-permission-notice');
  }

  async openFromNavbar() {
    await this.eventsNavTrigger.click();
    await this.oneTimeEventMenuItem.click();
  }

  async selectGroupInModal(groupId) {
    await this.groupPickerModal.waitFor({ state: 'visible' });
    await this.page.getByTestId(`select-event-group-${groupId}`).click();
  }

  async fillEventForm({
    title,
    place,
    startsAtDate,
    startsAtTime,
    endsAtDate,
    endsAtTime,
    deadlineDate,
    deadlineTime,
    capacityLimit,
    description,
  }) {
    if (title !== undefined) {
      await this.titleInput.fill(title);
    }
    if (place !== undefined) {
      await this.placeInput.fill(place);
    }
    if (startsAtDate !== undefined) {
      await this.startsAtDateInput.fill(startsAtDate);
    }
    if (startsAtTime !== undefined) {
      await this.startsAtTimeInput.fill(startsAtTime);
    }
    if (endsAtDate !== undefined) {
      await this.endsAtDateInput.fill(endsAtDate);
    }
    if (endsAtTime !== undefined) {
      await this.endsAtTimeInput.fill(endsAtTime);
    }
    if (deadlineDate !== undefined) {
      await this.deadlineDateInput.fill(deadlineDate);
    }
    if (deadlineTime !== undefined) {
      await this.deadlineTimeInput.fill(deadlineTime);
    }
    if (capacityLimit !== undefined && capacityLimit !== null) {
      await this.capacityInput.fill(String(capacityLimit));
    }
    if (description !== undefined && description !== null) {
      await this.descriptionInput.fill(description);
    }
  }

  async submit() {
    await this.submitBtn.click();
  }
}
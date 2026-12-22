export class GroupEditPage {
  /**
   * @param {import('@playwright/test').Page} page
   */
  constructor(page) {
    this.page = page;
    this.container = page.getByTestId('group-edit-container');
    this.loading = page.getByTestId('group-edit-loading');
    this.errorBox = page.getByTestId('group-edit-error');
    this.title = page.getByTestId('group-edit-title');
    this.form = page.getByTestId('group-edit-form');
    this.nameInput = page.getByTestId('group-edit-name-input');
    this.descriptionInput = page.getByTestId('group-edit-description-input');
    this.visibilitySelect = page.getByTestId('group-edit-visibility-select');
    this.submitBtn = page.getByTestId('group-edit-submit-btn');
    this.successAlert = page.getByTestId('group-edit-success');
    this.formErrorAlert = page.getByTestId('group-edit-form-error');
    this.conflictAlert = page.getByTestId('group-edit-conflict');
    this.reloadLatestBtn = page.getByTestId('reload-latest-group-btn');
    this.membersList = page.getByTestId('group-edit-members-list');
    this.detailBtn = page.getByTestId('group-edit-detail-btn');
  }

  async goto(groupId) {
    await this.page.goto(`/groups/${groupId}/edit`);
  }

  async reload() {
    await this.page.reload();
  }

  async fillAndSave({ name, description, visibility }) {
    if (name !== undefined) {
      await this.nameInput.fill(name);
    }
    if (description !== undefined) {
      await this.descriptionInput.fill(description);
    }
    if (visibility !== undefined) {
      await this.visibilitySelect.selectOption(visibility);
    }
    await this.submitBtn.click();
  }
}
export class GroupDetailPage {
  /**
   * @param {import('@playwright/test').Page} page
   */
  constructor(page) {
    this.page = page;
    this.container = page.getByTestId('group-detail-container');
    this.loading = page.getByTestId('group-detail-loading');
    this.errorBox = page.getByTestId('group-detail-error');
    this.groupName = page.getByTestId('group-detail-name');
    this.visibility = page.getByTestId('group-detail-visibility');
    this.description = page.getByTestId('group-detail-description');
    this.noDescription = page.getByTestId('group-detail-no-description');
    this.membersCount = page.getByTestId('group-members-count');
    this.membersRestricted = page.getByTestId('group-members-restricted');
    this.membersList = page.getByTestId('group-members-list');
    this.memberItems = page.getByTestId('group-member-item');
    this.editGroupBtn = page.getByTestId('detail-edit-group-btn');
    this.switchGroupBtn = page.getByTestId('switch-group-btn');
    this.pickerModal = page.getByTestId('group-picker-modal');
  }

  async goto(groupId) {
    await this.page.goto(`/groups/${groupId}`);
  }

  async reload() {
    await this.page.reload();
  }

  selectGroupInPicker(groupId) {
    return this.page.getByTestId(`select-group-${groupId}`);
  }
}
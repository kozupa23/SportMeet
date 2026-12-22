export class GroupMembersPage {
  constructor(page) {
    this.page = page;

    // Rozbalovací menu akcí v Navbaru (na stránce GroupEdit)
    this.navbarActionsTrigger = page.getByTestId('navbar-actions-trigger');
    this.navbarActionsMenu = page.getByTestId('navbar-actions-menu');
    this.openAddMemberBtn = page.getByTestId('group-edit-add-member-btn');
    this.openRemoveMemberBtn = page.getByTestId('group-edit-remove-member-btn');

    // Modál AddMember
    this.addModal = page.getByTestId('add-member-modal');
    this.loginInput = page.getByTestId('add-member-login-input');
    this.emailInput = page.getByTestId('add-member-email-input');
    this.prepareAddBtn = page.getByTestId('prepare-add-member-btn');
    this.addConfirmationText = page.getByTestId('add-member-confirmation-text');
    this.confirmAddBtn = page.getByTestId('confirm-add-member-btn');
    this.cancelAddBtn = page.getByTestId('cancel-add-member-btn');
    this.addError = page.getByTestId('add-member-error');

    // Modál RemoveMember
    this.removeModal = page.getByTestId('remove-member-modal');
    this.removeSelect = page.getByTestId('remove-member-select');
    this.prepareRemoveBtn = page.getByTestId('prepare-remove-member-btn');
    this.removeConfirmationText = page.getByTestId('remove-member-confirmation-text');
    this.confirmRemoveBtn = page.getByTestId('confirm-remove-member-btn');
    this.cancelRemoveBtn = page.getByTestId('cancel-remove-member-btn');
    this.removeEmptyText = page.getByTestId('remove-member-empty');
    this.removeError = page.getByTestId('remove-member-error');
  }

  async openAddMemberModal() {
    await this.navbarActionsTrigger.waitFor({ state: 'visible' });
    await this.navbarActionsTrigger.click();
    await this.navbarActionsMenu.waitFor({ state: 'visible' });
    await this.openAddMemberBtn.waitFor({ state: 'visible' });
    await this.openAddMemberBtn.click();
    await this.addModal.waitFor({ state: 'visible' });
  }

  async openRemoveMemberModal() {
    await this.navbarActionsTrigger.waitFor({ state: 'visible' });
    await this.navbarActionsTrigger.click();
    await this.navbarActionsMenu.waitFor({ state: 'visible' });
    await this.openRemoveMemberBtn.waitFor({ state: 'visible' });
    await this.openRemoveMemberBtn.click();
    await this.removeModal.waitFor({ state: 'visible' });
  }

  async addMember(login, email) {
    await this.addModal.waitFor({ state: 'visible' });
    await this.loginInput.fill(login);
    await this.emailInput.fill(email);
    await this.prepareAddBtn.click();
    await this.addConfirmationText.waitFor({ state: 'visible' });
    await this.confirmAddBtn.click();

    await Promise.race([
      this.addModal.waitFor({ state: 'hidden' }),
      this.addError.waitFor({ state: 'visible' }),
    ]);

    if (await this.addError.isVisible()) {
      const message = (await this.addError.textContent())?.trim();
      throw new Error(`AddMember chyba: ${message || 'neznámá chyba'}`);
    }
  }

  async removeMemberByValue(userIdOrOptionValue) {
    await this.removeModal.waitFor({ state: 'visible' });
    await this.removeSelect.selectOption(String(userIdOrOptionValue));
    await this.prepareRemoveBtn.click();
    await this.removeConfirmationText.waitFor({ state: 'visible' });
    await this.confirmRemoveBtn.click();

    await Promise.race([
      this.removeModal.waitFor({ state: 'hidden' }),
      this.removeError.waitFor({ state: 'visible' }),
    ]);

    if (await this.removeError.isVisible()) {
      const message = (await this.removeError.textContent())?.trim();
      throw new Error(`RemoveMember chyba: ${message || 'neznámá chyba'}`);
    }
  }
}
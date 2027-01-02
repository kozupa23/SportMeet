export function validateRegistration(form) {
  const errors = {};

  const login = form.login.trim();
  if (!login) {
    errors.login = 'register.validation.loginRequired';
  } else if (login.length < 2 || login.length > 80) {
    errors.login = 'register.validation.loginInvalid';
  }

  const name = form.display_name.trim();
  if (!name || name.length > 255) {
    errors.display_name = 'register.validation.displayNameRequired';
  }

  const email = form.email.trim();
  if (!email) {
    errors.email = 'register.validation.emailRequired';
  } else if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    errors.email = 'register.validation.emailInvalid';
  }

  if (!form.password.trim()) {
    errors.password = 'register.validation.passwordRequired';
  } else if (
    form.password.length < 8 ||
    !/\p{Lu}/u.test(form.password) ||
    !/[0-9]/.test(form.password) ||
    new TextEncoder().encode(form.password).length > 72
  ) {
    errors.password = 'register.validation.passwordWeak';
  }

  if (!form.confirmPassword) {
    errors.confirmPassword = 'register.validation.confirmPasswordRequired';
  } else if (form.password !== form.confirmPassword) {
    errors.confirmPassword = 'register.validation.confirmPasswordMismatch';
  }

  return errors;
}
const form = document.querySelector('#login-form');
const submit = document.querySelector('#auth-submit');
const message = document.querySelector('#auth-message');
const password = document.querySelector('#password');
const csrf = document.querySelector('#csrf');
let setupRequired = false;
let token;

function announce(text, isError = false) {
  message.textContent = text;
  message.classList.toggle('auth-error', isError);
  message.hidden = !text;
}

async function load() {
  try {
    const response = await fetch('/auth/bootstrap', { cache: 'no-store' });
    if (!response.ok) throw new Error();
    ({ setupRequired, csrf: token } = await response.json());
    csrf.name = token.parameterName;
    csrf.value = token.token;
    if (setupRequired) {
      document.querySelector('#auth-title').textContent = 'Set up the front desk';
      document.querySelector('#auth-intro').textContent = 'Create the first administrator account for this hotel.';
      document.querySelector('#password-hint').hidden = false;
      password.autocomplete = 'new-password';
      password.minLength = 12;
      password.maxLength = 72;
      password.setAttribute('aria-describedby', 'password-hint');
      submit.textContent = 'Create administrator';
    } else {
      const query = new URLSearchParams(location.search);
      if (query.has('error')) announce('The email or password was incorrect.', true);
      if (query.has('logout')) announce('You have signed out.');
    }
    submit.disabled = false;
  } catch {
    announce('Could not reach the authentication service. Reload to try again.', true);
  }
}

form.addEventListener('submit', async event => {
  if (!token || submit.disabled) {
    event.preventDefault();
    return;
  }
  if (!setupRequired) return;
  event.preventDefault();
  submit.disabled = true;
  announce('');
  const credentials = { email: form.elements.email.value, password: password.value };
  try {
    const response = await fetch('/auth/setup', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', [token.headerName]: token.token },
      body: JSON.stringify(credentials)
    });
    if (response.status === 409) {
      location.replace('/login.html');
      return;
    }
    if (!response.ok) {
      const error = await response.json().catch(() => ({}));
      throw new Error(error.errors?.join(' · ') || error.detail || 'Could not create the administrator.');
    }
    form.submit();
  } catch (error) {
    announce(error.message, true);
    submit.disabled = false;
  }
});

load();

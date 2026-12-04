const form = document.querySelector('#login-form');
const submit = document.querySelector('#auth-submit');
const message = document.querySelector('#auth-message');
const password = document.querySelector('#password');
const csrf = document.querySelector('#csrf');
const toggle = document.querySelector('#auth-toggle');
const alternate = document.querySelector('#auth-alternate');
const createHotel = document.querySelector('#create-hotel');
const visibility = document.querySelector('#password-visibility');
const heading = document.querySelector('#auth-title');
const roleField = document.querySelector('#requested-role');
const role = form.elements.role;
const hotelNameField = document.querySelector('#hotel-name-field');
const hotelName = form.elements.hotelName;
const codeField = document.querySelector('#hotel-code-field');
const hotelCode = form.elements.hotelCode;
const passwordHint = document.querySelector('#password-hint');
const authCopy = {
  signin: ['Sign in', 'Use the staff account issued by your hotel.', 'Sign in'],
  setup: ['Set up Hotel Management', 'Create the platform administrator and name the first hotel.', 'Create administrator'],
  newHotel: ['Register a hotel', 'Create a workspace and its hotel administrator account.', 'Create hotel'],
  register: ['Request staff access', 'Choose your role. Your hotel administrator will review your request.',
    'Submit request']
};
let mode = 'signin';
let token;

function announce(text, isError = false) {
  message.textContent = text;
  message.classList.toggle('auth-error', isError);
  message.hidden = !text;
}

function setPasswordVisibility(shown) {
  password.type = shown ? 'text' : 'password';
  visibility.textContent = shown ? 'Hide' : 'Show';
  visibility.setAttribute('aria-label', shown ? 'Hide password' : 'Show password');
}

function showMode(nextMode) {
  mode = nextMode;
  const [title, description, buttonLabel] = authCopy[mode];
  heading.textContent = title;
  document.querySelector('#auth-intro').textContent = description;
  submit.textContent = buttonLabel;
  toggle.textContent = mode === 'signin' ? 'Request staff access' : 'Back to sign-in';
  alternate.hidden = mode === 'setup';
  createHotel.hidden = mode !== 'signin';
  roleField.hidden = role.disabled = mode !== 'register';
  codeField.hidden = hotelCode.disabled = mode !== 'register';
  hotelNameField.hidden = hotelName.disabled = mode !== 'setup' && mode !== 'newHotel';
  passwordHint.hidden = mode === 'signin';
  password.value = '';
  setPasswordVisibility(false);
  if (mode === 'signin') {
    password.autocomplete = 'current-password';
    password.removeAttribute('minlength');
    password.removeAttribute('maxlength');
    password.removeAttribute('aria-describedby');
  } else {
    password.autocomplete = 'new-password';
    password.minLength = 12;
    password.maxLength = 72;
    password.setAttribute('aria-describedby', 'password-hint');
  }
}

async function load() {
  try {
    const response = await fetch('/auth/bootstrap', { cache: 'no-store' });
    if (!response.ok) throw new Error();
    const bootstrap = await response.json();
    token = bootstrap.csrf;
    if (bootstrap.workspaceName) {
      document.querySelector('#workspace-name').textContent = bootstrap.workspaceName;
      document.title = bootstrap.workspaceName + ' | Staff portal';
    }
    csrf.name = token.parameterName;
    csrf.value = token.token;
    showMode(bootstrap.setupRequired ? 'setup' : 'signin');
    if (!bootstrap.setupRequired) {
      const query = new URLSearchParams(location.search);
      if (query.has('error')) announce('Sign-in failed. Check your credentials or ask whether your account was approved.', true);
      if (query.has('logout')) announce('You have signed out.');
    }
    submit.disabled = false;
  } catch {
    announce('Could not reach the authentication service. Reload to try again.', true);
  }
}

visibility.addEventListener('click', () => setPasswordVisibility(password.type === 'password'));

toggle.addEventListener('click', () => {
  if (submit.disabled) return;
  announce('');
  showMode(mode === 'signin' ? 'register' : 'signin');
  heading.focus();
});

createHotel.addEventListener('click', () => {
  if (submit.disabled) return;
  announce('');
  showMode('newHotel');
  heading.focus();
});

form.addEventListener('submit', async event => {
  if (!token || submit.disabled) {
    event.preventDefault();
    return;
  }
  if (mode === 'signin') return;
  event.preventDefault();
  submit.disabled = true;
  announce('');
  const credentials = { email: form.elements.email.value, password: password.value };
  const registering = mode === 'register';
  if (registering) {
    credentials.role = role.value;
    credentials.hotelCode = hotelCode.value.trim();
  } else {
    credentials.hotelName = hotelName.value.trim();
  }
  const endpoint = { register: '/auth/register', newHotel: '/auth/hotels', setup: '/auth/setup' }[mode];
  try {
    const response = await fetch(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', [token.headerName]: token.token },
      body: JSON.stringify(credentials)
    });
    if (response.status === 409 && mode === 'setup') {
      location.replace('/login.html');
      return;
    }
    if (!response.ok) {
      const error = await response.json().catch(() => ({}));
      throw new Error(error.errors?.join(' · ') || error.detail || 'Could not create the account.');
    }
    if (registering) {
      showMode('signin');
      heading.focus();
      role.value = '';
      announce('Ask your hotel administrator to review your request before signing in.');
      submit.disabled = false;
      return;
    }
    form.submit();
  } catch (error) {
    announce(error.message, true);
    submit.disabled = false;
  }
});

load();

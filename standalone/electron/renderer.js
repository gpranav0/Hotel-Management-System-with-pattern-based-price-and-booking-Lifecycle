const byId = id => document.getElementById(id);
const nav = document.querySelector('nav');
const actions = byId('actions');
const records = byId('records');
const notice = byId('notice');
const dialog = byId('action-dialog');
const form = byId('action-form');
const fieldsBox = byId('fields');
const message = byId('action-message');
const result = byId('result');
const submit = byId('submit-action');
const close = byId('close-action');

const field = (label, type = 'text', options = {}) => ({ label, type, ...options });
const select = (label, ...choices) => field(label, 'select', { choices });
const number = (label, max, value = '') => field(label, 'number', { min: 1, max, value });
const roomType = select('Room type', 'SINGLE', 'DOUBLE', 'SUITE');
const dateFields = [field('Arrival', 'date'), field('Departure', 'date')];
const occupants = number('Guests', 4, '1');
const email = field('Guest email', 'email', { maxLength: 254 });
const coupon = field('Coupon', 'text', { optional: true });
const room = number('Room number', 999);
const booking = number('Reservation number', 2147483647);
const stay = [roomType, ...dateFields, occupants];
const invoiceColumns = ['Reservation', 'Lodging (₹)', 'Tax (₹)', 'Services (₹)', 'Total (₹)'];
const reservationColumns = ['Reservation', 'Room', 'Guest', 'Arrival', 'Departure', 'Status',
  'Total (₹)', 'Paid (₹)', 'Balance (₹)'];

const pages = {
  rooms: {
    title: 'Rooms', columns: ['Room', 'Type', 'Status'], empty: 'No rooms.',
    actions: ['availability', 'quote', 'maintenance'],
  },
  reservations: {
    title: 'Reservations', columns: reservationColumns, empty: 'No reservations yet.',
    actions: ['hold', 'pay', 'check-in', 'check-out', 'invoice', 'reschedule', 'cancel', 'service', 'review'],
  },
  guests: {
    title: 'Guests', columns: ['Name', 'Email'], empty: 'No guests registered yet.',
    actions: ['register', 'waitlist'],
  },
  housekeeping: {
    title: 'Housekeeping', columns: ['Room', 'Status'], empty: 'No rooms need cleaning.',
    actions: ['clean-start', 'clean-finish'],
  },
  audit: {
    title: 'Reports & audit', columns: ['Recent activity'], empty: 'No activity recorded yet.',
    actions: ['report'],
  },
};

const operations = {
  availability: {
    title: 'Find available rooms', button: 'Find rooms', fields: stay, columns: ['Room', 'Type'],
    empty: 'No rooms match those dates and guest count.',
  },
  quote: {
    title: 'Price quote', button: 'Get quote', fields: [...stay, coupon],
    columns: ['Lodging (₹)', 'Discount (₹)', 'Tax (₹)', 'Total (₹)', 'Deposit (₹)'],
  },
  maintenance: {
    title: 'Block a room for maintenance', button: 'Block room',
    fields: [room, ...dateFields], success: 'Maintenance block added.',
  },
  register: {
    title: 'Register guest', button: 'Save guest',
    fields: [email, field('Full name', 'text', { maxLength: 120 })], success: 'Guest registered.',
  },
  waitlist: {
    title: 'Join waitlist', button: 'Add to waitlist',
    fields: [email, ...stay], success: 'Guest added to the waitlist.',
  },
  hold: {
    title: 'Hold a room', button: 'Hold room', fields: [
      email, ...stay, select('Rate plan', 'FLEXIBLE', 'NON_REFUNDABLE'), coupon,
    ], idempotent: true, columns: reservationColumns,
    success: 'Room held. Record the deposit to confirm the reservation.',
  },
  pay: {
    title: 'Record simulated payment', button: 'Record payment', fields: [
      booking, field('Payment in ₹ (separate split amounts with commas)', 'text', {
        pattern: '\\s*\\d+(\\.\\d{1,2})?(\\s*,\\s*\\d+(\\.\\d{1,2})?)*\\s*',
        placeholder: '1000.00 or 700.00, 300.00',
      }),
    ], idempotent: true, columns: reservationColumns, success: 'Payment recorded.',
  },
  'check-in': { title: 'Check in', button: 'Check in', fields: [booking], success: 'Guest checked in.' },
  'check-out': {
    title: 'Check out', button: 'Check out', fields: [booking], columns: invoiceColumns,
    success: 'Guest checked out. The room was added to the cleaning queue.',
  },
  invoice: { title: 'View invoice', button: 'Find invoice', fields: [booking], columns: invoiceColumns },
  reschedule: {
    title: 'Change stay dates', button: 'Save dates', fields: [booking, ...dateFields], success: 'Stay dates updated.',
  },
  cancel: {
    title: 'Cancel reservation', button: 'Cancel reservation', fields: [booking], columns: ['Refund (₹)'],
    success: 'Reservation cancelled.',
  },
  service: {
    title: 'Add room service', button: 'Add service', fields: [
      booking, select('Service', 'MEAL', 'BREAKFAST', 'LAUNDRY', 'SPA', 'AIRPORT_PICKUP'), number('Quantity', 100, '1'),
    ], success: 'Service added to the bill.',
  },
  review: {
    title: 'Record guest review', button: 'Save review', fields: [
      booking, email, number('Stars', 5), field('Comment', 'textarea', { optional: true, maxLength: 1000 }),
    ], success: 'Review saved.',
  },
  'clean-start': { title: 'Start cleaning', button: 'Start cleaning', fields: [room], success: 'Cleaning started.' },
  'clean-finish': { title: 'Complete cleaning', button: 'Complete cleaning', fields: [room], success: 'Room is available.' },
  report: {
    title: 'Occupancy and payments', button: 'Run report',
    fields: [field('Start date', 'date'), field('End date (exclusive)', 'date')],
    columns: ['Occupied room nights', 'Available room nights', 'Net payments (₹)'],
  },
};

let page = 'rooms';
let revision = 0;
let currentOperation;
let requestKey;
let saving = false;

function textElement(tag, value, className) {
  const element = document.createElement(tag);
  element.textContent = value;
  if (className) element.className = className;
  return element;
}

function sentence(value) {
  const words = value.toLowerCase().replaceAll('_', ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function showMessage(target, content, error = false) {
  target.textContent = content;
  target.classList.toggle('error', error);
}

function showTable(target, columns, rows, empty = 'No records found.') {
  if (!rows.length) {
    target.replaceChildren(textElement('p', empty, 'empty'));
    return;
  }
  const table = document.createElement('table');
  const headings = table.createTHead().insertRow();
  for (const name of columns) {
    const th = textElement('th', name, name.endsWith('(₹)') ? 'number' : '');
    th.scope = 'col';
    headings.append(th);
  }
  const body = table.createTBody();
  for (const values of rows) {
    const row = body.insertRow();
    values.forEach((value, index) => {
      const cell = row.insertCell();
      if (columns[index] === 'Status') {
        const status = textElement('span', sentence(value), 'status');
        status.dataset.status = value;
        cell.append(status);
      } else {
        cell.textContent = columns[index] === 'Type' ? sentence(value) : value;
        if (columns[index].endsWith('(₹)')) cell.className = 'number';
      }
    });
  }
  target.replaceChildren(table);
}

async function run(command, fields) {
  try {
    return await window.hotel.run(command, fields);
  } catch {
    return { error: 'Could not reach local hotel storage. Try again.' };
  }
}

async function showPage(next) {
  const version = ++revision;
  page = next;
  const view = pages[page];
  byId('title').textContent = view.title;
  for (const button of nav.querySelectorAll('button')) {
    if (button.dataset.page === page) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  }
  const buttons = view.actions.map((command, index) => {
    const button = textElement('button', operations[command].title, index ? 'secondary' : '');
    button.type = 'button';
    button.addEventListener('click', () => openAction(command));
    return button;
  });
  actions.replaceChildren(...buttons);
  showMessage(notice, 'Loading…');
  records.replaceChildren();
  const response = await run(page);
  if (version !== revision) return;
  if (response.error) {
    showMessage(notice, response.error, true);
    return;
  }
  const rows = page === 'audit' ? response.rows.reverse() : response.rows;
  showMessage(notice, rows.length ? `${rows.length} ${rows.length === 1 ? 'record' : 'records'}` : '');
  showTable(records, view.columns, rows, view.empty);
}

function inputFor(spec, index) {
  const label = textElement('label', spec.label, spec.type === 'textarea' || spec.pattern ? 'wide' : '');
  const input = document.createElement(['select', 'textarea'].includes(spec.type) ? spec.type : 'input');
  input.name = String(index);
  input.required = !spec.optional;
  if (spec.choices) {
    for (const value of spec.choices) {
      const option = textElement('option', sentence(value));
      option.value = value;
      input.append(option);
    }
  } else if (spec.type !== 'textarea') input.type = spec.type;
  for (const property of ['min', 'max', 'maxLength', 'value', 'pattern', 'placeholder']) {
    if (spec[property] !== undefined) input[property] = spec[property];
  }
  label.append(input);
  return label;
}

function openAction(command) {
  currentOperation = command;
  requestKey = globalThis.crypto.randomUUID();
  const operation = operations[command];
  byId('action-title').textContent = operation.title;
  fieldsBox.replaceChildren(...operation.fields.map(inputFor));
  fieldsBox.hidden = false;
  result.replaceChildren();
  showMessage(message, '');
  submit.textContent = operation.button;
  submit.hidden = false;
  dialog.showModal();
}

form.addEventListener('submit', async event => {
  event.preventDefault();
  if (saving) return;
  saving = true;
  const operation = operations[currentOperation];
  const values = [...new FormData(form).values()];
  if (operation.idempotent) values.unshift(requestKey);
  submit.disabled = close.disabled = true;
  showMessage(message, 'Working…');
  result.replaceChildren();
  const response = await run(currentOperation, values);
  submit.disabled = close.disabled = saving = false;
  if (response.error) {
    showMessage(message, response.error, true);
    return;
  }
  showMessage(message, operation.success || '');
  if (operation.columns) showTable(result, operation.columns, response.rows, operation.empty);
  if (operation.success) {
    fieldsBox.hidden = submit.hidden = true;
    close.focus();
    await showPage(page);
  }
});

close.addEventListener('click', () => dialog.close());
dialog.addEventListener('cancel', event => { if (saving) event.preventDefault(); });
nav.addEventListener('click', event => {
  const next = event.target.closest('[data-page]')?.dataset.page;
  if (next) showPage(next);
});
byId('refresh').addEventListener('click', () => showPage(page));
showPage('rooms');

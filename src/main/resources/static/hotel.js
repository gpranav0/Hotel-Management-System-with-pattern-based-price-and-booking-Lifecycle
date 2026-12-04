const pages = {
  overview: ['Overview', '▦'], reservations: ['Reservations', '▤'], rooms: ['Rooms', '▥'],
  guests: ['Guests', '♙'], housekeeping: ['Housekeeping', '◇'], reports: ['Reports', '◫'],
  settings: ['Hotel settings', '⚙'], hotels: ['All hotels', '▦']
};
const frontDeskPages = ['overview', 'reservations', 'rooms', 'guests'];
const operationsPages = [...frontDeskPages, 'housekeeping', 'reports'];
const staffRoles = [
  ['FRONT_DESK', 'Front desk'],
  ['HOUSEKEEPER', 'Housekeeping'],
  ['MANAGER', 'Manager']
];
const view = document.querySelector('#view');
const modal = document.querySelector('#modal');
const form = document.querySelector('#action-form');
const formError = document.querySelector('#form-error');
const submit = document.querySelector('#submit');
const dismiss = document.querySelector('#dismiss');
const toast = document.querySelector('#toast');
const state = { rooms: [], guests: [], reservations: [], hotels: [], report: null, audit: [], availability: null, error: '', loaded: false };
let active = 'overview';
let action;
let selected;
let noticeTimer;
let session;
let pendingAccounts = [];
const dateParts = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit'
});
function isoDate(offset = 0) {
  const date = new Date(Date.now() + offset * 86400000);
  const parts = Object.fromEntries(dateParts.formatToParts(date).map(part => [part.type, part.value]));
  return parts.year + '-' + parts.month + '-' + parts.day;
}
document.querySelector('#today').textContent = new Intl.DateTimeFormat('en-IN', {
  timeZone: 'Asia/Kolkata', weekday: 'long', month: 'long', day: 'numeric', year: 'numeric'
}).format(new Date());

const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
})[char]);
const label = value => String(value).toLowerCase().replaceAll('_', ' ').replace(/\b\w/g, char => char.toUpperCase());
const roleLabel = code => staffRoles.find(([role]) => role === code)?.[1] ||
  (code === 'ADMIN' ? 'Administrator' : 'Staff');
const money = value => new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR'
}).format(value / 100);
const icon = symbol => '<span class="icon" aria-hidden="true">' + symbol + '</span>';
const pill = value => '<span class="pill ' + escape(value.toLowerCase().replaceAll('_', '-')) + '">' + escape(label(value)) + '</span>';
const button = (text, command, css = 'secondary', id = '') =>
  '<button type="button" class="button ' + css + '" data-action="' + command + '"' +
  (id === '' ? '' : ' data-id="' + id + '"') + '>' + text + '</button>';
const go = name => { location.hash = name; };
const json = (method, body, key) => ({
  method, headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    ...(key ? { 'Idempotency-Key': key } : {}) },
  ...(body === undefined ? {} : { body: JSON.stringify(body) })
});
async function api(path, options) {
  if (session) {
    const headers = { ...options?.headers };
    if (options?.method) headers[session.csrf.headerName] = session.csrf.token;
    if (path !== 'session' && !path.startsWith('platform/')) headers['X-Hotel-Id'] = session.hotelId;
    options = { ...options, headers };
  }
  const response = await fetch('/api/' + path, options);
  if (response.status === 401 || (response.status === 403 &&
      (await fetch('/api/session', { cache: 'no-store' })).status === 401)) {
    location.replace('/login.html');
    throw new Error('Sign in again to continue.');
  }
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    throw new Error(error.errors?.join(' · ') || error.detail ||
      (response.status === 403 ? 'This action is not available for your account.' :
        'The hotel API returned HTTP ' + response.status + '.'));
  }
  return response.status === 204 ? undefined : response.json();
}
function notify(message) {
  clearTimeout(noticeTimer);
  toast.textContent = message;
  toast.hidden = false;
  noticeTimer = setTimeout(() => { toast.hidden = true; }, 4200);
}
async function refresh() {
  try {
    if (session.role === 'HOUSEKEEPER') {
      state.rooms = await api('housekeeping');
    } else {
      [state.rooms, state.guests, state.reservations] = await Promise.all([
        api('rooms'), api('guests'), api('reservations')
      ]);
    }
    if (session.platformAdmin) state.hotels = await api('platform/hotels');
    state.error = '';
    state.loaded = true;
  } catch (error) {
    state.error = error.message;
  }
  document.querySelector('#connection').textContent = state.error ? 'Connection unavailable' : 'Connected to hotel';
  document.querySelector('#connection-dot').classList.toggle('online', !state.error);
  render();
}
function table(headers, rows, empty = 'No records yet.') {
  if (!rows.length) return '<div class="empty">' + escape(empty) + '</div>';
  return '<div class="table-wrap"><table><thead><tr>' + headers.map(header => '<th scope="col">' + header + '</th>').join('') +
    '</tr></thead><tbody>' + rows.map(row => '<tr>' + row.map(cell => '<td>' + cell + '</td>').join('') +
    '</tr>').join('') + '</tbody></table></div>';
}
function head(title, subtitle, actions = '') {
  return '<div class="page-head"><div><h1>' + title + '</h1><p>' + subtitle + '</p></div>' +
    '<div class="toolbar">' + actions + '</div></div>';
}
function metric(name, value, symbol) {
  return '<article class="metric"><div class="metric-top">' + name + icon(symbol) +
    '</div><strong>' + (state.loaded ? value : '—') + '</strong></article>';
}
function reservationRows(bookings, detail = false) {
  return bookings.map(booking => [
    '<strong>#' + booking.id + '</strong>', escape(booking.guest), booking.room,
    ...(detail ? [escape(booking.stay.arrival), escape(booking.stay.departure)] : []),
    pill(booking.status), ...(detail ? [money(booking.balance)] : []),
    button('View', 'details', 'secondary', booking.id)
  ]);
}
function overview() {
  const waiting = state.rooms.filter(room => ['DIRTY', 'CLEANING'].includes(room.status)).length;
  const arrivals = state.reservations.filter(booking => booking.status === 'CONFIRMED' && booking.stay.arrival === isoDate()).length;
  const roomTypes = ['SINGLE', 'DOUBLE', 'SUITE'].map(type => {
    const rooms = state.rooms.filter(room => room.type === type);
    const count = rooms.filter(room => room.status === 'AVAILABLE').length;
    return '<div><div class="legend"><span>' + label(type) + '</span><strong>' + count + ' / ' + rooms.length +
      '</strong></div><div class="track"><span style="width:' + (rooms.length ? count / rooms.length * 100 : 0) + '%"></span></div></div>';
  }).join('');
  return '<section class="hero"><div><h1>Front desk overview</h1><p>Manage arrivals, room stays, and housekeeping.</p>' +
    button('+ New reservation', 'hold', 'gold') + '</div></section>' +
    '<section class="metrics" aria-label="Hotel summary">' +
    metric('Ready rooms', state.rooms.filter(room => room.status === 'AVAILABLE').length, '▥') +
    metric('Arrivals today', arrivals, '▤') +
    metric('Checked in', state.reservations.filter(booking => booking.status === 'CHECKED_IN').length, '♙') +
    metric('Cleaning queue', waiting, '◇') + '</section><div class="lower">' +
    '<section class="panel"><header class="panel-head"><h2>Recent reservations</h2>' +
    button('View all', 'reservations') + '</header>' +
    table(['ID', 'Guest', 'Room', 'Status', ''], reservationRows(state.reservations.slice().reverse().slice(0, 6)),
      'No reservations yet. Create a reservation to get started.') + '</section>' +
    '<section class="panel"><header class="panel-head"><h2>Ready rooms by type</h2></header><div class="room-breakdown">' +
    roomTypes + '</div></section></div>';
}
function reservations() {
  return head('Reservations', 'Manage stays from room hold through checkout.', button('+ New reservation', 'hold', 'primary')) +
    '<section class="panel">' + table(['ID', 'Guest', 'Room', 'Arrival', 'Departure', 'Status', 'Balance', ''],
      reservationRows(state.reservations.slice().reverse(), true)) + '</section>';
}
function rooms() {
  const inventory = state.availability || state.rooms;
  return head('Rooms', 'Check inventory, search by dates, and block rooms for maintenance.',
    button('Price quote', 'quote') + button('Find availability', 'availability', 'primary')) +
    '<section class="panel"><header class="panel-head"><h2>' + (state.availability ? 'Available for selected dates' : 'Room inventory') +
    '</h2>' + (state.availability ? button('Show all rooms', 'clear-availability') : '') + '</header>' +
    table(['Room', 'Type', 'Current status', ''], inventory.map(room => [
      '<strong>' + room.number + '</strong>', label(room.type), pill(room.status),
      session.role === 'FRONT_DESK' ? '' : button('Block dates', 'block', 'secondary', room.number)
    ]), 'No compatible rooms are available for these dates.') + '</section>';
}
function guests() {
  return head('Guests', 'Register guests and manage waitlist requests.',
    button('Join waitlist', 'waitlist') + button('+ Register guest', 'register', 'primary')) +
    '<section class="panel">' + table(['Name', 'Email'], state.guests.map(guest => [
      '<strong>' + escape(guest.name) + '</strong>', escape(guest.email)
    ]), 'No guests registered yet.') + '</section>';
}
function housekeeping() {
  const queue = state.rooms.filter(room => ['DIRTY', 'CLEANING'].includes(room.status));
  return head('Housekeeping', 'Track rooms awaiting cleaning and return them to service.') +
    '<section class="panel">' + table(['Room', 'Type', 'Status', ''], queue.map(room => [
      '<strong>' + room.number + '</strong>', label(room.type), pill(room.status),
      room.status === 'DIRTY' ? button('Start cleaning', 'clean', 'secondary', room.number)
        : button('Complete cleaning', 'complete', 'primary', room.number)
    ]), 'No rooms are waiting for cleaning.') + '</section>';
}
function reports() {
  const report = state.report;
  return head('Reports', 'Review room-night totals, payments, and recent activity.',
    button('Load audit log', 'audit') + button('Run date report', 'report', 'primary')) +
    (report ? '<section class="metrics">' + metric('Booked room-nights', report.roomNights, '▤') +
      metric('Available room-nights', report.availableNights, '▥') + metric('Net payments', money(report.netPayments), '◫') + '</section>' : '') +
    '<section class="panel"><header class="panel-head"><h2>Audit log</h2></header>' +
    table(['Activity'], state.audit.slice().reverse().map(entry => [escape(entry)]), 'Load the audit log to view activity.') + '</section>';
}
function settings() {
  return head('Hotel settings', 'Choose the name staff see on the sign-in page and dashboard.') +
    '<section class="panel"><header class="panel-head"><h2>Hotel name</h2>' +
    button('Change hotel name', 'rename-hotel') + '</header><div class="info">' +
    escape(session.workspaceName) + '</div></section>' +
    (session.hotelCode ? '<section class="panel settings-code"><header class="panel-head"><h2>Staff registration code</h2></header>' +
      '<div class="info"><p><strong>' + escape(session.hotelCode) +
      '</strong></p><p>Share this code with staff who need to request access to this hotel.</p></div></section>' : '');
}
function hotels() {
  return head('All hotels', 'Open a hotel to view its dashboard and manage its staff accounts.') +
    '<section class="panel">' + table(['Hotel', 'Current workspace', ''], state.hotels.map((hotel, index) => [
      escape(hotel.name), hotel.id === session.hotelId ? 'Active' : '',
      hotel.id === session.hotelId ? '' : button('Open hotel', 'switch-hotel', 'secondary', index)
    ])) + '</section>';
}
function displayWorkspaceName(name) {
  document.querySelector('#workspace-name').textContent = name;
  document.title = name + ' | Staff portal';
}
const screens = { overview, reservations, rooms, guests, housekeeping, reports, settings, hotels };
function render() {
  const error = state.error ? '<section class="panel info"><p>' + escape(state.error) + '</p>' +
    button('Retry connection', 'refresh') + '</section>' : '';
  if (!session) {
    view.innerHTML = error || '<p>Loading your account…</p>';
    return;
  }
  const visiblePages = session.platformAdmin ? ['hotels', ...operationsPages, 'settings'] :
    session.role === 'HOUSEKEEPER' ? ['housekeeping'] :
    session.role === 'FRONT_DESK' ? frontDeskPages :
      session.admin || session.role === 'MANAGER' ? [...operationsPages, 'settings'] : operationsPages;
  active = location.hash.slice(1);
  if (!visiblePages.includes(active)) active = visiblePages[0];
  document.querySelector('#breadcrumb').textContent = pages[active][0];
  document.querySelector('#nav').innerHTML = visiblePages.map(key => {
    const [name, symbol] = pages[key];
    return '<button type="button" data-action="' + key + '"' + (active === key ? ' aria-current="page"' : '') + '>' +
      icon(symbol) + name + '</button>';
  }).join('');
  view.innerHTML = error + screens[active]();
}
const field = (name, title, options = {}) => ({ name, title, ...options });
const dateFields = (stay = {}) => [
  field('arrival', 'Arrival', { type: 'date', value: stay.arrival || isoDate() }),
  field('departure', 'Departure', { type: 'date', value: stay.departure || isoDate(1) })
];
const types = ['SINGLE', 'DOUBLE', 'SUITE'];
const typeField = field('type', 'Room type', { choices: types });
const occupants = field('guests', 'Guests', { type: 'number', min: 1, max: 4, value: 1 });
const coupon = field('coupon', 'Coupon (optional)', { optional: true, wide: true });
const stayFields = () => [typeField, occupants, ...dateFields()];
const guestField = () => field('email', 'Registered guest', {
  wide: true, choices: state.guests.map(guest => [guest.email, guest.name + ' · ' + guest.email])
});
function control(item) {
  const { name, title, type = 'text', value = '', optional, wide, choices, min, max, minlength, maxlength,
    autocomplete, placeholder } = item;
  const control = choices
    ? '<select name="' + name + '" required>' + choices.map(option => {
      const [key, text] = Array.isArray(option) ? option : [option, label(option)];
      return '<option value="' + escape(key) + '"' + (key === value ? ' selected' : '') + '>' + escape(text) + '</option>';
    }).join('') + '</select>'
    : '<input name="' + name + '" type="' + type + '" value="' + escape(value) + '"' +
      (optional ? '' : ' required') + (min === undefined ? '' : ' min="' + min + '"') +
      (max === undefined ? '' : ' max="' + max + '"') + (maxlength ? ' maxlength="' + maxlength + '"' : '') +
      (minlength ? ' minlength="' + minlength + '"' : '') +
      (autocomplete ? ' autocomplete="' + autocomplete + '"' : '') +
      (placeholder ? ' placeholder="' + escape(placeholder) + '"' : '') + '>';
  return '<label' + (wide ? ' class="wide"' : '') + '>' + escape(title) + control + '</label>';
}
function open(title, fields, run, caption = 'Save', body = '') {
  action = run;
  document.querySelector('#modal-title').textContent = title;
  document.querySelector('#fields').innerHTML = body + fields.map(control).join('');
  formError.hidden = true;
  submit.hidden = !run;
  submit.textContent = caption;
  dismiss.textContent = run ? 'Cancel' : 'Close';
  if (!modal.open) modal.showModal();
  else (document.querySelector('#fields input, #fields select') || dismiss).focus();
}
function show(title, lines) {
  open(title, [], null, '', '<div class="wide info">' +
    lines.map(line => '<p>' + escape(line) + '</p>').join('') + '</div>');
}
function amounts(value) {
  return value.split(',').map(raw => {
    const part = raw.trim();
    if (!/^\d+(?:\.\d{1,2})?$/.test(part)) throw new Error('Enter positive INR amounts with up to two decimal places.');
    const [whole, fraction = ''] = part.split('.');
    const paise = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
    if (!Number.isSafeInteger(paise) || paise <= 0) throw new Error('Enter a valid positive amount.');
    return paise;
  });
}
function quoteLines(quote) {
  return ['Lodging ' + money(quote.lodging), 'Discount ' + money(quote.discount),
    'Tax ' + money(quote.tax), 'Total ' + money(quote.total), 'Deposit ' + money(quote.deposit)];
}
function details(booking) {
  selected = booking;
  const actions = [];
  if (['HELD', 'CONFIRMED', 'CHECKED_IN'].includes(booking.status) && booking.balance > 0) actions.push(button('Record payment', 'payment', 'primary'));
  if (booking.status === 'CONFIRMED') actions.push(button('Check in', 'checkin', 'primary'), button('Change dates', 'move'));
  if (['HELD', 'CONFIRMED'].includes(booking.status)) actions.push(button('Cancel reservation', 'cancel'));
  if (booking.status === 'CHECKED_IN') actions.push(button('Add service', 'service'), button('Check out', 'checkout', 'primary'));
  if (booking.status === 'CHECKED_OUT') actions.push(button('View invoice', 'invoice', 'primary'), button('Leave a review', 'review'));
  open('Reservation #' + booking.id, [], null, '', '<div class="wide info">' +
    '<p><strong>' + escape(booking.guest) + '</strong> · Room ' + booking.room + '</p>' +
    '<p>' + escape(booking.stay.arrival) + ' to ' + escape(booking.stay.departure) + '</p>' +
    '<p>' + pill(booking.status) + '</p><p>Paid ' + money(booking.paid) + ' · Balance ' + money(booking.balance) + '</p>' +
    (actions.length ? '<div class="action-list">' + actions.join('') + '</div>' : '') + '</div>');
}
const bookingPath = () => 'reservations/' + selected.id;
const toStayPayload = data => ({ ...data, guests: Number(data.guests) });
async function updated(message) {
  modal.close();
  await refresh();
  notify(message);
}
function guestRequired() {
  if (state.guests.length) return false;
  openRegister(true);
  return true;
}
function openRegister(continueToBooking = false) {
  open('Register guest', [
    field('name', 'Full name', { wide: true, maxlength: 120 }),
    field('email', 'Email address', { type: 'email', wide: true, maxlength: 254 })
  ], async data => {
    await api('guests', json('POST', data));
    await updated('Guest registered.');
    if (continueToBooking) handlers.hold();
  }, 'Register guest');
}
function simpleBooking(title, endpoint, message) {
  open(title, [], async () => {
    await api(bookingPath() + '/' + endpoint, json('POST'));
    await updated(message);
  }, title, '<p class="wide">Confirm for reservation #' + selected.id + '.</p>');
}
function invoiceLines(invoice) {
  return ['Reservation #' + invoice.reservation, 'Lodging ' + money(invoice.lodging),
    'Tax ' + money(invoice.tax), 'Services ' + money(invoice.services), 'Total ' + money(invoice.total)];
}
const handlers = {
  'switch-hotel': async index => {
    const hotel = state.hotels[index];
    if (!hotel) return;
    await api('platform/hotels/' + hotel.id, json('PUT'));
    Object.assign(state, { rooms: [], guests: [], reservations: [], report: null, audit: [], availability: null,
      loaded: false });
    selected = null;
    pendingAccounts = [];
    await start();
    go('overview');
    notify('Opened ' + hotel.name + '.');
  },
  'rename-hotel': () => open('Change hotel name', [
    field('name', 'Hotel name', { wide: true, maxlength: 100, value: session.workspaceName })
  ], async data => {
    const workspace = await api('workspace', json('PUT', { name: data.name.trim() }));
    session.workspaceName = workspace.name;
    displayWorkspaceName(workspace.name);
    modal.close();
    render();
    notify('Hotel name updated.');
  }, 'Save name'),
  refresh: () => session ? refresh() : start(),
  logout: async () => {
    if (!session) { location.replace('/login.html'); return; }
    const response = await fetch('/auth/logout', {
      method: 'POST', headers: { [session.csrf.headerName]: session.csrf.token }
    });
    if (response.ok || response.status === 401 || (response.status === 403 &&
        (await fetch('/api/session', { cache: 'no-store' })).status === 401)) {
      location.replace('/login.html?logout');
      return;
    }
    throw new Error('Could not sign out. Reload and try again.');
  },
  'staff-accounts': () => open('Staff accounts', [], null, '', '<div class="wide action-list">' +
    button('Create staff account', 'add-account', 'primary') +
    button('View accounts', 'staff-directory') +
    button('Review account requests', 'account-requests') + '</div>'),
  'staff-directory': async () => {
    const accounts = await api('accounts');
    open('Accounts · ' + session.workspaceName, [], null, '', '<div class="wide">' +
      table(['Email', 'Role', 'Status'], accounts.map(account => [
        escape(account.email), escape(account.platformAdmin ? 'Superuser' : roleLabel(account.role)),
        account.enabled ? 'Active' : 'Pending approval'
      ])) + '</div>');
  },
  'account-requests': async () => {
    pendingAccounts = await api('accounts/requests');
    open('Account requests', [], null, '', '<div class="wide">' +
      table(['Email', 'Requested role', ''], pendingAccounts.map((account, index) => [
        escape(account.email), escape(roleLabel(account.role)), button('Review', 'approve-account', 'secondary', index)
      ]), 'No account requests are waiting for approval.') + '</div>');
  },
  'approve-account': index => {
    const account = pendingAccounts[index];
    if (!account) return;
    open('Approve account', [], async () => {
      await api('accounts/requests/approve', json('POST', { email: account.email }));
      await handlers['account-requests']();
      notify(roleLabel(account.role) + ' account approved.');
    }, 'Approve account', '<p class="wide">Allow <strong>' + escape(account.email) +
      '</strong> to sign in as ' + escape(roleLabel(account.role)) + '?</p>');
  },
  'add-account': () => open('Create staff account', [
    field('email', 'Staff email', { type: 'email', wide: true, maxlength: 254 }),
    field('role', 'Account role', { choices: staffRoles, wide: true }),
    field('password', 'Password (at least 12 characters)', {
      type: 'password', wide: true, minlength: 12, maxlength: 72, autocomplete: 'new-password'
    })
  ], async data => {
    await api('accounts', json('POST', data));
    modal.close();
    form.reset();
    notify(roleLabel(data.role) + ' account created.');
  }, 'Create staff account'),
  register: () => openRegister(),
  details: id => {
    const booking = state.reservations.find(entry => entry.id === id);
    if (booking) details(booking);
  },
  hold: () => {
    if (guestRequired()) return;
    const key = crypto.randomUUID();
    open('New reservation', [guestField(), ...stayFields(),
      field('ratePlan', 'Rate plan', { choices: ['FLEXIBLE', 'NON_REFUNDABLE'] }), coupon], async data => {
      const booking = await api('reservations', json('POST', toStayPayload(data), key));
      await updated('Room held for 10 minutes. Record the deposit to confirm.');
      go('reservations');
      details(booking);
    }, 'Hold room');
  },
  payment: () => {
    const key = crypto.randomUUID();
    const amount = selected.status === 'HELD' ? selected.quote.deposit : selected.balance;
    open('Record simulated payment', [
      field('amount', 'Amount in INR (comma-separated to split)', { wide: true, value: (amount / 100).toFixed(2) })
    ], async data => {
      const booking = await api(bookingPath() + '/payments', json('POST', { partsPaise: amounts(data.amount) }, key));
      await updated('Payment recorded.');
      details(booking);
    }, 'Record payment');
  },
  checkin: () => simpleBooking('Check in', 'check-in', 'Guest checked in.'),
  checkout: () => open('Check out', [], async () => {
    const invoice = await api(bookingPath() + '/check-out', json('POST'));
    await updated('Checkout complete. Room added to the cleaning queue.');
    show('Invoice', invoiceLines(invoice));
  }, 'Check out', '<p class="wide">Check out reservation #' + selected.id + ' and issue its invoice?</p>'),
  invoice: async () => show('Invoice', invoiceLines(await api(bookingPath() + '/invoice'))),
  move: () => open('Change reservation dates', dateFields(selected.stay), async data => {
    await api(bookingPath() + '/dates', json('PATCH', data));
    await updated('Reservation dates changed.');
  }, 'Change dates'),
  cancel: () => open('Cancel reservation', [], async () => {
    const result = await api(bookingPath() + '/cancel', json('POST'));
    await updated('Reservation cancelled. Refund ' + money(result.refundPaise) + '.');
  }, 'Cancel reservation', '<p class="wide">Cancel reservation #' + selected.id + '?</p>'),
  service: () => open('Add room service', [
    field('service', 'Service', { choices: ['MEAL', 'BREAKFAST', 'LAUNDRY', 'SPA', 'AIRPORT_PICKUP'] }),
    field('quantity', 'Quantity', { type: 'number', min: 1, max: 20, value: 1 })
  ], async data => {
    await api(bookingPath() + '/services', json('POST', { ...data, quantity: Number(data.quantity) }));
    await updated('Service added to the bill.');
  }, 'Add service'),
  review: () => open('Leave a review', [
    field('email', 'Guest email', { type: 'email', value: selected.guest }),
    field('stars', 'Rating (1–5)', { type: 'number', min: 1, max: 5, value: 5 }),
    field('comment', 'Comment', { optional: true, wide: true, maxlength: 1000 })
  ], async data => {
    await api(bookingPath() + '/review', json('POST', { ...data, stars: Number(data.stars) }));
    await updated('Review saved.');
  }, 'Save review'),
  quote: () => open('Price quote', [...stayFields(), coupon], async data => {
    show('Price quote', quoteLines(await api('quotes', json('POST', toStayPayload(data)))));
  }, 'Calculate quote'),
  availability: () => open('Find available rooms', stayFields(), async data => {
    state.availability = await api('rooms/available?' + new URLSearchParams(data));
    modal.close();
    render();
  }, 'Search rooms'),
  'clear-availability': () => { state.availability = null; render(); },
  block: id => open('Block room ' + id + ' for maintenance', dateFields(), async data => {
    await api('rooms/' + id + '/maintenance', json('POST', data));
    state.availability = null;
    await updated('Maintenance block added.');
  }, 'Block dates'),
  waitlist: () => {
    if (!state.guests.length) { openRegister(); return; }
    open('Join waitlist', [guestField(), ...stayFields()], async data => {
      await api('waitlist', json('POST', toStayPayload(data)));
      await updated('Guest added to the waitlist.');
    }, 'Join waitlist');
  },
  clean: id => cleanRoom(id, false),
  complete: id => cleanRoom(id, true),
  report: () => open('Occupancy and payments', dateFields(), async data => {
    state.report = await api('reports?' + new URLSearchParams(data));
    modal.close();
    render();
  }, 'Run report'),
  audit: async () => { state.audit = await api('audit'); render(); }
};
async function cleanRoom(id, complete) {
  await api('housekeeping/' + id, json('PUT', { complete }));
  await updated(complete ? 'Cleaning complete. Room available.' : 'Cleaning started.');
}
modal.addEventListener('cancel', event => {
  if (submit.disabled) event.preventDefault();
});
document.addEventListener('click', async event => {
  if (event.target.closest('[data-close]')) {
    if (!submit.disabled) modal.close();
    return;
  }
  const target = event.target.closest('[data-action]');
  if (!target) return;
  const command = target.dataset.action;
  if (Object.hasOwn(pages, command)) { go(command); return; }
  try { await handlers[command]?.(Number(target.dataset.id)); }
  catch (error) { notify(error.message); }
});
form.addEventListener('submit', async event => {
  event.preventDefault();
  if (!action || submit.disabled) return;
  const data = Object.fromEntries(new FormData(form));
  submit.disabled = true;
  formError.hidden = true;
  try { await action(data); }
  catch (error) { formError.textContent = error.message; formError.hidden = false; }
  finally { submit.disabled = false; }
});
async function start() {
  try {
    session = await api('session');
    displayWorkspaceName(session.workspaceName);
    document.querySelector('#account-email').textContent = session.email;
    document.querySelector('#account-role').textContent = session.platformAdmin ? 'Superuser' : roleLabel(session.role);
    document.querySelector('#add-account').hidden = !session.admin;
    await refresh();
  } catch (error) {
    state.error = error.message;
    document.querySelector('#connection').textContent = 'Connection unavailable';
    render();
  }
}

window.addEventListener('hashchange', render);
render();
start();


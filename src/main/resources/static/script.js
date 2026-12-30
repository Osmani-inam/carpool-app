// ---------- state ----------
let token = localStorage.getItem('carpool_token') || null;
let userId = localStorage.getItem('carpool_userId') || null;
let userName = localStorage.getItem('carpool_userName') || null;
let isAdmin = localStorage.getItem('carpool_admin') === 'true';
let stompClient = null;
let currentSeatRideId = null;
let requestPollingTimer = null;
let knownPendingRequestIds = new Set();
let popupRequest = null;
let knownAcceptedBookingIds = new Set();
const PUBLIC_RIDE_REFRESH_INTERVAL_MS = 60_000;

function apiBase(){ const v=document.getElementById('apiBase').value.trim().replace(/\/$/, ''); return v || window.location.origin; }

// ---------- tabs ----------
function setActiveTab(tabName){
  document.querySelectorAll('#tabs button').forEach(b => b.classList.toggle('active', b.dataset.tab === tabName));
  document.querySelectorAll('main section').forEach(s => s.classList.toggle('active', s.id === 'tab-' + tabName));
}

document.getElementById('tabs').addEventListener('click', e => {
  if (e.target.tagName !== 'BUTTON') return;
  setActiveTab(e.target.dataset.tab);
  if (e.target.dataset.tab === 'myrides' && token) { loadIncomingRequests(true); loadMyRides(); }
  if (e.target.dataset.tab === 'admin' && token && isAdmin) loadAdminRides();
});

function renderAuthInfo(){
  const el = document.getElementById('authInfo');
  el.innerHTML = token ? `Logged in as <b>${userName}</b> (id ${userId})${isAdmin ? ' · <b>ADMIN</b>' : ''}` : 'Not logged in';
  const adminBtn = document.getElementById('adminTabBtn');
  if (adminBtn) adminBtn.style.display = (token && isAdmin) ? '' : 'none';
}
renderAuthInfo();
if (token) startRequestPolling();

function showMsg(id, text, ok){
  const el = document.getElementById(id);
  el.textContent = text;
  el.className = 'msg ' + (ok ? 'ok' : 'err');
}

async function api(path, {method='GET', body=null, auth=true} = {}){
  const headers = {'Content-Type': 'application/json'};
  if (auth && token) headers['Authorization'] = 'Bearer ' + token;
  const res = await fetch(apiBase() + path, {
    method, headers, body: body ? JSON.stringify(body) : undefined
  });
  let data = null;
  try { data = await res.json(); } catch(e) { /* no body */ }
  if (!res.ok) {
    const errMsg = (data && data.error) ? data.error : (res.status + ' ' + res.statusText);
    throw new Error(errMsg);
  }
  return data;
}

// ---------- auth ----------
let otpCountdownTimer = null;
let otpResendLock = false;

function setOtpMeta(text){
  document.getElementById('otpMeta').textContent = text;
}

function setOtpTimerText(text){
  const el = document.getElementById('otpTimer');
  el.textContent = text;
}

function updateOtpButtonLabel(label){
  document.getElementById('sendOtpBtn').textContent = label;
}

function startOtpCountdown(seconds){
  const btn = document.getElementById('sendOtpBtn');
  let remaining = seconds;
  otpResendLock = true;
  btn.disabled = true;
  btn.style.opacity = '0.6';
  updateOtpButtonLabel(`Resend in ${remaining}s`);
  setOtpTimerText(`Resend in ${remaining}s`);

  if (otpCountdownTimer) clearInterval(otpCountdownTimer);
  otpCountdownTimer = setInterval(() => {
    remaining -= 1;
    if (remaining <= 0) {
      clearInterval(otpCountdownTimer);
      otpResendLock = false;
      btn.disabled = false;
      btn.style.opacity = '1';
      updateOtpButtonLabel('Send OTP');
      setOtpTimerText('Resend available now');
      setOtpMeta('OTP expired. Request a new code to continue.');
      return;
    }
    updateOtpButtonLabel(`Resend in ${remaining}s`);
    setOtpTimerText(`Resend in ${remaining}s`);
  }, 1000);
}

function showOtpError(message){
  alert(message);
  setOtpMeta(message);
}

async function signup(){
  try{
    const body = {
      name: document.getElementById('su_name').value,
      phone: document.getElementById('su_phone').value,
      email: document.getElementById('su_email').value
    };
    const res = await api('/api/auth/signup/start', {method:'POST', body, auth:false});
    if (res.status === 'exists') {
      document.getElementById('su_exists').style.display = 'block';
      document.getElementById('su_exists_text').textContent =
        'This number is already registered with ' + res.maskedEmail + '. Log in, or change the email if it is wrong.';
      showMsg('su_msg', res.message, false);
      return;
    }
    document.getElementById('su_exists').style.display = 'none';
    document.getElementById('su_otp_row').style.display = 'block';
    showMsg('su_msg', res.message, true);
  }catch(e){ showMsg('su_msg', e.message, false); }
}

async function verifySignup(){
  try{
    const body = { phone: document.getElementById('su_phone').value,
                   otp: document.getElementById('su_otp').value };
    const data = await api('/api/auth/signup/verify', {method:'POST', body, auth:false});
    setSession(data);
    showMsg('su_msg', 'Email verified. Account created and you are logged in.', true);
    setActiveTab('portfolio'); loadPublicUpcoming();
  }catch(e){ showMsg('su_msg', e.message, false); }
}

function goToLogin(){
  document.getElementById('li_phone').value = document.getElementById('su_phone').value;
  document.getElementById('li_phone').scrollIntoView({behavior:'smooth'});
  showMsg('li_msg', 'Click Send OTP - it will go to your registered email.', true);
}

function showChangeEmail(){
  document.getElementById('ce_row').style.display = 'block';
  document.getElementById('ce_email').focus();
}

async function startChangeEmail(){
  try{
    const body = { phone: document.getElementById('su_phone').value,
                   newEmail: document.getElementById('ce_email').value };
    const res = await api('/api/auth/change-email/start', {method:'POST', body, auth:false});
    document.getElementById('ce_otp_row').style.display = 'block';
    showMsg('su_msg', res.message, true);
  }catch(e){ showMsg('su_msg', e.message, false); }
}

async function verifyChangeEmail(){
  try{
    const body = { phone: document.getElementById('su_phone').value,
                   otp: document.getElementById('ce_otp').value };
    const data = await api('/api/auth/change-email/verify', {method:'POST', body, auth:false});
    setSession(data);
    showMsg('su_msg', 'Email changed successfully. You are logged in.', true);
    setActiveTab('portfolio'); loadPublicUpcoming();
  }catch(e){ showMsg('su_msg', e.message, false); }
}

async function requestOtp(){
  try{
    const phone = document.getElementById('li_phone').value;
    const endpoint = otpResendLock ? '/api/auth/resend-otp' : '/api/auth/send-otp';
    const res = await api(endpoint, {method:'POST', body:{phone}, auth:false});
    document.getElementById('li_otp').value = res.otp || '';
    setOtpMeta(`OTP expires in ${res.expiresInSeconds} seconds.`);
    const resendSeconds = Math.max(0, Number(res.resendInSeconds || 30));
    startOtpCountdown(resendSeconds);
    showMsg('li_msg', res.message, true);
  }catch(e){
    showOtpError(e.message);
    showMsg('li_msg', e.message, false);
  }
}

async function login(){
  try{
    const body = {
      phone: document.getElementById('li_phone').value,
      otp: document.getElementById('li_otp').value
    };
    const data = await api('/api/auth/login', {method:'POST', body, auth:false});
    setSession(data);
    setOtpMeta('OTP verified successfully.');
    setOtpTimerText('Verified');
    showMsg('li_msg', 'Logged in with phone + OTP.', true);
    setActiveTab('portfolio');
    loadPublicUpcoming();
  }catch(e){
    showOtpError(e.message);
    showMsg('li_msg', e.message, false);
  }
}

function setSession(data){
  token = data.token; userId = data.userId; userName = data.name; isAdmin = !!data.admin;
  localStorage.setItem('carpool_admin', isAdmin ? 'true' : 'false');
  localStorage.setItem('carpool_token', token);
  localStorage.setItem('carpool_userId', userId);
  localStorage.setItem('carpool_userName', userName);
  renderAuthInfo();
  loadCarsIntoDropdown();
  loadCars();
  startRequestPolling();
}

function logout(){
  token = null; userId = null; userName = null; isAdmin = false;
  localStorage.removeItem('carpool_admin');
  localStorage.removeItem('carpool_token');
  localStorage.removeItem('carpool_userId');
  localStorage.removeItem('carpool_userName');
  renderAuthInfo();
  stopRequestPolling();
}

function startRequestPolling(){
  stopRequestPolling();
  loadIncomingRequests(true);
  loadMyBookings(true);
  requestPollingTimer = setInterval(() => {
    loadIncomingRequests(false);
    loadMyBookings(false);
  }, 3000);
}

function stopRequestPolling(){
  if (requestPollingTimer) clearInterval(requestPollingTimer);
  requestPollingTimer = null;
  knownPendingRequestIds = new Set();
  knownAcceptedBookingIds = new Set();
  popupRequest = null;
  document.getElementById('requestPopup').classList.remove('show');
}

async function loadIncomingRequests(initialLoad){
  if (!token) return;
  try{
    const requests = await api('/api/requests/incoming');
    const pending = requests.filter(r => r.status === 'PENDING');
    const el = document.getElementById('incomingRequests');
    el.innerHTML = pending.length ? pending.map(r => `
      <div class="req"><span>Ride ${r.rideId} · ${r.seatLabel} · ${r.passengerName || 'Passenger'}</span>
        <span><button class="btn small" onclick="respondToRequest(${r.id}, 'accept')">Accept</button>
        <button class="btn small danger" onclick="respondToRequest(${r.id}, 'reject')">Reject</button></span></div>`).join('')
      : '<p class="muted">No pending requests.</p>';

    const newRequest = initialLoad
      ? pending[0]
      : pending.find(r => !knownPendingRequestIds.has(r.id));
    if (newRequest && !popupRequest) showOwnerRequestPopup(newRequest);
    knownPendingRequestIds = new Set(pending.map(r => r.id));
  }catch(e){
    document.getElementById('incomingRequests').textContent = e.message;
    showMsg('req_msg', `Request monitor error: ${e.message}`, false);
  }
}

function showOwnerRequestPopup(request){
  popupRequest = request;
  document.getElementById('requestPopupText').textContent =
    `${request.passengerName || 'A passenger'} requested ${request.seatLabel} on ride ${request.rideId}.`;
  document.getElementById('requestPopup').classList.add('show');
}

async function loadMyBookings(initialLoad){
  if (!token) return;
  try{
    const requests = await api('/api/requests/my');
    const accepted = requests.filter(r => r.status === 'ACCEPTED' && r.ownerPhone);
    const booking = initialLoad
      ? accepted[accepted.length - 1]
      : accepted.find(r => !knownAcceptedBookingIds.has(r.id));
    if (booking) {
      alert(`Your seat is confirmed for ride ${booking.rideId}, ${booking.seatLabel}. Car owner phone: ${booking.ownerPhone}`);
    }
    knownAcceptedBookingIds = new Set(accepted.map(r => r.id));
  }catch(e){ /* passenger booking updates are optional */ }
}

function respondToPopupRequest(action){
  if (!popupRequest) return;
  respondToRequest(popupRequest.id, action);
}

async function respondToRequest(requestId, action){
  try{
    const data = await api(`/api/requests/${requestId}/${action}`, {method:'PATCH'});
    if (popupRequest && popupRequest.id === requestId) {
      popupRequest = null;
      document.getElementById('requestPopup').classList.remove('show');
    }
    showMsg('req_msg', `Request ${data.status.toLowerCase()} for seat ${data.seatLabel}.`, true);
    loadIncomingRequests(true);
  }catch(e){ showMsg('req_msg', e.message, false); }
}

// ---------- cars ----------
async function createCar(){
  try{
    const body = {
      model: document.getElementById('car_model').value,
      numberPlate: document.getElementById('car_plate').value,
      totalSeats: parseInt(document.getElementById('car_seats').value, 10)
    };
    await api('/api/cars', {method:'POST', body});
    showMsg('car_msg', 'Car saved. You can use it for future rides.', true);
    await loadCars();
    loadCarsIntoDropdown();
  }catch(e){ showMsg('car_msg', e.message, false); }
}

async function loadCars(){
  const el = document.getElementById('carList');
  const form = document.getElementById('carForm');
  const addAnotherButton = document.getElementById('addAnotherCarBtn');
  if (!token) {
    el.textContent = 'Log in first.';
    form.hidden = false;
    addAnotherButton.hidden = true;
    return;
  }
  try{
    const cars = await api('/api/cars/my');
    el.innerHTML = cars.length ? cars.map(c =>
      `<div class="ride"><div><div class="route">${c.model} — ${c.numberPlate}</div>
       <div class="meta">${c.totalSeats} seats: ${c.seatLayout.join(', ')}</div></div>
       <span class="pill">id ${c.id}</span></div>`).join('') : 'No cars yet.';
    form.hidden = cars.length > 0;
    addAnotherButton.hidden = cars.length === 0;
  }catch(e){ el.textContent = e.message; }
}

function showCarForm(){
  document.getElementById('carForm').hidden = false;
  document.getElementById('addAnotherCarBtn').hidden = true;
  document.getElementById('car_model').focus();
}

async function loadCarsIntoDropdown(){
  const sel = document.getElementById('pr_car');
  if (!token) return;
  try{
    const cars = await api('/api/cars/my');
    sel.innerHTML = cars.map(c => `<option value="${c.id}">${c.model} (${c.numberPlate})</option>`).join('');
  }catch(e){ /* ignore */ }
}

// ---------- post ride ----------
async function postRide(){
  try{
    const body = {
      carId: parseInt(document.getElementById('pr_car').value, 10),
      origin: document.getElementById('pr_origin').value,
      destination: document.getElementById('pr_destination').value,
      pickupPoint: document.getElementById('pr_pickup').value,
      rideDate: document.getElementById('pr_date').value,
      rideTime: document.getElementById('pr_time').value + ':00',
      endTime: document.getElementById('pr_end_time').value + ':00',
      pricePerSeat: parseFloat(document.getElementById('pr_price').value)
    };
    const ride = await api('/api/rides', {method:'POST', body});
    showMsg('pr_msg', `Ride posted (id ${ride.id}).`, true);
    loadPublicUpcoming();
  }catch(e){ showMsg('pr_msg', e.message, false); }
}

// ---------- browse / search ----------
async function searchRides(){
  try{
    const origin = document.getElementById('s_origin').value;
    const destination = document.getElementById('s_destination').value;
    const date = document.getElementById('s_date').value;
    const rides = await api(`/api/rides/search?origin=${encodeURIComponent(origin)}&destination=${encodeURIComponent(destination)}&date=${date}`, {auth:false});
    renderRideList('searchResults', rides, true);
    showMsg('s_msg', `${rides.length} ride(s) found.`, true);
  }catch(e){ showMsg('s_msg', e.message, false); }
}

function renderRideList(containerId, rides, clickable, deletable){
  const el = document.getElementById(containerId);
  if (!rides.length){ el.innerHTML = '<p class="muted">No rides found.</p>'; return; }
  el.innerHTML = rides.map(r => `
    <div class="ride" ${clickable ? `onclick="loadSeatMap(${r.id})" style="cursor:pointer"` : ''}>
      <div>
        <div class="route">${r.origin} → ${r.destination}</div>
        <div class="meta">${r.rideDate} at ${r.rideTime} · ₹${r.pricePerSeat}/seat · ${r.ownerName} · ${r.carModel} · pickup: ${r.pickupPoint || '—'}${r.ownerPhone && deletable ? ' · ' + r.ownerPhone : ''}</div>
      </div>
      <div style="display:flex;gap:8px;align-items:center">
        <span class="pill ${r.status.toLowerCase()}">${r.status} · id ${r.id}</span>
        ${deletable ? `<button class="btn small secondary" onclick="event.stopPropagation(); deleteRide(${r.id})">🗑 Delete</button>` : ''}
      </div>
    </div>`).join('');
}

async function loadSeatMap(rideId){
  currentSeatRideId = rideId;
  const wrap = document.getElementById('seatMapWrap');
  wrap.innerHTML = 'Loading...';
  try{
    const ride = await api(`/api/rides/${rideId}`, {auth:false});
    wrap.innerHTML = `<div class="route">${ride.origin} → ${ride.destination} · ride id ${ride.id}</div>
      <div class="seat-map">${ride.seats.map(s => `
        <div class="seat ${s.status.toLowerCase()}" title="${s.seatLabel} (${s.status})"
             onclick="requestSeat(${ride.id}, ${s.id}, '${s.status}')">
          <div class="icon">${s.status==='AVAILABLE' ? '💺' : (s.status==='HELD' ? '⏳' : '🚫')}</div>
          ${s.seatLabel}
        </div>`).join('')}
      </div>
      <p class="muted">💺 available &nbsp; ⏳ held (pending owner response) &nbsp; 🚫 booked</p>`;
  }catch(e){ wrap.textContent = e.message; }
}

async function requestSeat(rideId, seatId, status){
  if (status !== 'AVAILABLE'){ alert('This seat is not available.'); return; }
  if (!token){ alert('Log in as a passenger first.'); return; }
  try{
    const req = await api(`/api/rides/${rideId}/seats/${seatId}/request`, {method:'POST'});
    alert('Seat requested. The car owner has been notified.');
    loadSeatMap(rideId);
  }catch(e){ alert('Error: ' + e.message); }
}

// ---------- my rides & requests ----------
async function loadMyRides(){
  const el = document.getElementById('myRidesList');
  if (!token){ el.textContent = 'Log in first.'; return; }
  try{
    const rides = await api('/api/rides/my');
    renderRideList('myRidesList', rides, true, true);
  }catch(e){ el.textContent = e.message; }
}

async function deleteRide(rideId){
  if (!confirm('Delete ride ' + rideId + ' permanently? This cannot be undone.')) return;
  try{
    await api(isAdmin ? `/api/admin/rides/${rideId}` : `/api/rides/${rideId}`, {method:'DELETE'});
    alert('Ride deleted.');
  }catch(e){ alert('Could not delete: ' + e.message); }
  loadMyRides();
  if (isAdmin) loadAdminRides();
  loadPublicUpcoming();
}

async function loadAdminRides(){
  const el = document.getElementById('adminRidesList');
  if (!token || !isAdmin){ el.textContent = 'Admin login required.'; return; }
  try{
    const rides = await api('/api/admin/rides');
    renderRideList('adminRidesList', rides, false, true);
    loadAdminReview();
  }catch(e){ showMsg('admin_msg', e.message, false); }
}

async function respondRequest(action){
  const id = document.getElementById('req_id').value;
  try{
    const data = await api(`/api/requests/${id}/${action}`, {method:'PATCH'});
    showMsg('req_msg', `Request ${data.status.toLowerCase()} for seat ${data.seatLabel}.`, true);
  }catch(e){ showMsg('req_msg', e.message, false); }
}

async function updateStatus(){
  try{
    const rideId = document.getElementById('st_rideId').value;
    const status = document.getElementById('st_status').value;
    const ride = await api(`/api/rides/${rideId}/status?status=${status}`, {method:'PATCH'});
    showMsg('st_msg', `Ride ${ride.id} is now ${ride.status}.`, true);
  }catch(e){ showMsg('st_msg', e.message, false); }
}

// ---------- live location ----------
function connectAndShare(){
  const rideId = document.getElementById('live_rideId').value;
  if (!rideId){ showMsg('live_msg', 'Enter a ride id first.', false); return; }
  const socket = new SockJS(apiBase() + '/ws');
  stompClient = Stomp.over(socket);
  stompClient.debug = null;
  stompClient.connect({}, () => {
    document.getElementById('liveDot').classList.add('on');
    showMsg('live_msg', 'Connected. Sending location...', true);
    const lat = parseFloat(document.getElementById('live_lat').value);
    const lng = parseFloat(document.getElementById('live_lng').value);
    stompClient.send(`/app/rides/${rideId}/location`, {}, JSON.stringify({lat, lng}));
  }, (err) => {
    showMsg('live_msg', 'WebSocket error: ' + err, false);
  });
}

function disconnectLive(){
  if (stompClient){ stompClient.disconnect(); stompClient = null; }
  document.getElementById('liveDot').classList.remove('on');
  showMsg('live_msg', 'Disconnected.', true);
}

function watchLocation(){
  const rideId = document.getElementById('live_rideId').value;
  if (!rideId){ showMsg('live_msg', 'Enter a ride id first.', false); return; }
  const socket = new SockJS(apiBase() + '/ws');
  const client = Stomp.over(socket);
  client.debug = null;
  client.connect({}, () => {
    document.getElementById('liveDot').classList.add('on');
    showMsg('live_msg', 'Watching for live updates...', true);
    client.subscribe(`/topic/rides/${rideId}/location`, msg => {
      const loc = JSON.parse(msg.body);
      document.getElementById('live_output').textContent =
        `Last update: lat ${loc.lat}, lng ${loc.lng} at ${loc.updatedAt}`;
    });
  }, (err) => showMsg('live_msg', 'WebSocket error: ' + err, false));
}

async function pollLocationOnce(){
  try{
    const rideId = document.getElementById('live_rideId').value;
    const loc = await api(`/api/rides/${rideId}/location`);
    document.getElementById('live_output').textContent =
      `lat ${loc.lat}, lng ${loc.lng} at ${loc.updatedAt}`;
  }catch(e){ showMsg('live_msg', e.message, false); }
}

// ---------- ratings ----------
async function submitRating(){
  try{
    const body = {
      rideId: parseInt(document.getElementById('rt_rideId').value, 10),
      ratedUserId: parseInt(document.getElementById('rt_userId').value, 10),
      stars: parseInt(document.getElementById('rt_stars').value, 10),
      comment: document.getElementById('rt_comment').value
    };
    await api('/api/ratings', {method:'POST', body});
    showMsg('rt_msg', 'Rating submitted.', true);
  }catch(e){ showMsg('rt_msg', e.message, false); }
}

async function viewRatings(){
  const el = document.getElementById('ratingsList');
  try{
    const id = document.getElementById('rt_view_userId').value;
    const ratings = await api(`/api/users/${id}/ratings`, {auth:false});
    el.innerHTML = ratings.length ? ratings.map(r =>
      `<div class="req"><span>⭐ ${r.stars} — ${r.comment || 'no comment'}</span></div>`).join('')
      : 'No ratings yet.';
  }catch(e){ el.textContent = e.message; }
}

// ---------- portfolio widget ----------
function isRideExpired(ride){
  if (!ride.rideDate) return false;
  const expiry = new Date(`${ride.rideDate}T${ride.rideTime || '23:59:59'}`).getTime();
  return Number.isFinite(expiry) && expiry <= Date.now();
}

async function loadPublicUpcoming(){
  const el = document.getElementById('publicUpcoming');
  const preview = document.getElementById('upcomingRidePreview');
  const allRidesCard = document.getElementById('publicUpcomingCard');
  const upcomingCard = document.getElementById('upcomingRideCard');

  try{
    const response = await api('/api/rides/upcoming', {auth:false});
    const rides = response.filter(ride =>
      (!ride.status || ride.status === 'UPCOMING') && !isRideExpired(ride));

    const allRideHtml = rides.length ? rides.map(r => `
      <div class="ride">
        <div>
          <div class="route">${r.origin} → ${r.destination}</div>
          <div class="meta">${r.rideDate} · ${r.rideTime} · ₹${r.pricePerSeat}/seat · ${r.seatsLeft} seat(s) left</div>
        </div>
        <button class="btn small" onclick="setActiveTab('browse'); loadSeatMap(${r.id})">View ride</button>
      </div>`).join('') : '<p class="muted">No rides available right now.</p>';

    const nextRides = rides.slice(0, 5);
    const upcomingHtml = nextRides.length ? nextRides.map(r => `
      <div class="ride">
        <div>
          <div class="route">${r.origin} → ${r.destination}</div>
          <div class="meta">${r.rideDate} · ${r.rideTime} · from ₹${r.pricePerSeat}</div>
        </div>
        <span class="pill">${r.seatsLeft} left</span>
      </div>`).join('') : '<p class="muted">No upcoming rides scheduled.</p>';

    el.innerHTML = allRideHtml;
    preview.innerHTML = upcomingHtml;
    allRidesCard.hidden = rides.length === 0;
    upcomingCard.hidden = rides.length === 0;
    showMsg('pf_msg', rides.length
      ? `${rides.length} ride(s) available for booking.`
      : 'No rides available right now.', true);
  }catch(e){
    el.replaceChildren();
    preview.replaceChildren();
    allRidesCard.hidden = true;
    upcomingCard.hidden = true;
    showMsg('pf_msg', e.message, false);
  }
}

// default date fields to today
const todayStr = new Date().toISOString().slice(0,10);
document.getElementById('pr_date').value = todayStr;
document.getElementById('s_date').value = todayStr;

setActiveTab('portfolio');
loadPublicUpcoming();
setInterval(loadPublicUpcoming, PUBLIC_RIDE_REFRESH_INTERVAL_MS);
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) loadPublicUpcoming();
});

async function loadAdminReview(){
  try{
    const users = await api('/api/admin/users');
    document.getElementById('adminUsersList').innerHTML = users.length
      ? users.map(u => `<div class="req"><div><b>${u.name}</b>${u.admin ? ' - <b>ADMIN</b>' : ''}<div class="muted">id ${u.id} - ${u.phone} - ${u.email || 'no email'}</div></div></div>`).join('')
      : 'No users yet.';
  }catch(e){ document.getElementById('adminUsersList').textContent = e.message; }
  try{
    const bookings = await api('/api/admin/bookings');
    document.getElementById('adminBookingsList').innerHTML = bookings.length
      ? bookings.map(b => `<div class="req"><div><b>${b.route}</b> - seat ${b.seatLabel}<div class="muted">${b.passengerName} - ${b.passengerPhone} - ride ${b.rideId}</div></div><span class="pill">${b.status}</span></div>`).join('')
      : 'No bookings yet.';
  }catch(e){ document.getElementById('adminBookingsList').textContent = e.message; }
  try{
    const ratings = await api('/api/admin/ratings');
    document.getElementById('adminRatingsList').innerHTML = ratings.length
      ? ratings.map(r => `<div class="req"><div><b>${r.stars} stars</b> ${r.ratedBy} to ${r.ratedUser}<div class="muted">ride ${r.rideId} - ${r.comment || ''}</div></div></div>`).join('')
      : 'No ratings yet.';
  }catch(e){ document.getElementById('adminRatingsList').textContent = e.message; }
}

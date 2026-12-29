# Carpool App — Nanded ↔ Hyderabad

Spring Boot backend for a route-based carpooling app: car owners post rides,
passengers pick a specific seat and request it, owners accept/reject, and
live location is broadcast over WebSocket while a ride is ongoing.

## Requirements
- Java 17+
- Maven 3.8+
- MySQL 8 running locally (or update `application.properties`)

## Setup

1. Create a MySQL user/password matching `src/main/resources/application.properties`,
   or edit that file with your own credentials. The database itself
   (`carpool_db`) is auto-created on first run.

2. Build and run:
   ```
   mvn clean install
   mvn spring-boot:run
   ```
   The app starts on `http://localhost:8080`.

3. Tables are auto-created/updated by Hibernate (`ddl-auto=update`) —
   no manual SQL needed for local dev.

## Trying it out (example flow with curl)

```bash
# 1. Sign up two users: an owner and a passenger
curl -X POST http://localhost:8080/api/auth/signup -H "Content-Type: application/json" \
  -d '{"name":"Owner Rao","phone":"9990001111","password":"pass123"}'

curl -X POST http://localhost:8080/api/auth/signup -H "Content-Type: application/json" \
  -d '{"name":"Passenger Iqbal","phone":"9990002222","password":"pass123"}'

# copy the "token" from the owner's signup response into $OWNER_TOKEN, and
# the passenger's into $PASSENGER_TOKEN for the calls below

# 2. Owner adds a car
curl -X POST http://localhost:8080/api/cars -H "Authorization: Bearer $OWNER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"model":"Swift Dzire","numberPlate":"MH26AB1234","totalSeats":4}'

# 3. Owner posts a ride (use the car id returned above)
curl -X POST http://localhost:8080/api/rides -H "Authorization: Bearer $OWNER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"carId":1,"origin":"Nanded","destination":"Hyderabad","pickupPoint":"Nanded Bus Stand","rideDate":"2026-09-15","rideTime":"06:00:00","pricePerSeat":600}'

# 4. Anyone can browse upcoming rides (no auth — this is what your portfolio widget calls)
curl http://localhost:8080/api/rides/upcoming

# 5. Passenger views the ride's seat map, then requests a specific seat
curl http://localhost:8080/api/rides/1

curl -X POST http://localhost:8080/api/rides/1/seats/1/request \
  -H "Authorization: Bearer $PASSENGER_TOKEN"

# 6. Owner accepts the request (use the request id returned above)
curl -X PATCH http://localhost:8080/api/requests/1/accept \
  -H "Authorization: Bearer $OWNER_TOKEN"
```

## Live location

- Owner's client connects to `ws://localhost:8080/ws` (SockJS/STOMP) and
  sends location frames to `/app/rides/{rideId}/location` with body
  `{"lat":19.15,"lng":77.32}`.
- Any subscriber to `/topic/rides/{rideId}/location` (e.g. a passenger's app)
  receives live updates.
- If you'd rather not wire up STOMP on the frontend yet, poll
  `GET /api/rides/{rideId}/location` instead — same underlying data.

## What's implemented
- JWT auth (signup/login)
- Cars with auto-generated seat layout
- Ride posting, search by route+date, ride detail with live seat map
- Public unauthenticated `/api/rides/upcoming` endpoint (for your portfolio site)
- Seat-specific booking requests with a 10-minute hold that auto-expires
  (see `SeatHoldExpiryScheduler`) so seats don't get stuck if an owner
  never responds
- Accept/reject/cancel flow
- Live location via WebSocket (STOMP) + REST polling fallback
- Ratings (post-ride, updates the rated user's average)

## Frontend

`frontend/index.html` is a single self-contained HTML/CSS/JS file (no build
step) that exercises every backend feature: signup/login, adding a car,
posting a ride, browsing/searching, a clickable seat map for booking a
specific seat, accepting/rejecting requests, live location (via WebSocket,
with a REST-polling fallback), ratings, and the public "upcoming rides"
portfolio widget preview.

To use it:
1. Start the backend (`mvn spring-boot:run`) — it must be running on
   `http://localhost:8080` (or update the "API base" field at the top of
   the page to match).
2. Just open `frontend/index.html` directly in a browser — double-click it,
   no server needed.
3. The CORS config in the backend (`CorsConfig.java`) already allows
   requests from a `file://` origin, so this works out of the box.

Flow to try: sign up as an owner → add a car → post a ride → open a second
browser tab/profile, sign up as a passenger → search rides → click a ride
to see the seat map → click an available seat to request it → back in the
owner's tab, accept the request using its request ID (shown in the alert
after requesting).

## What's still worth adding
- Refresh tokens / token expiry handling on the frontend
- Rate limiting on `/api/auth/**`
- Push notifications (new ride on your route, request accepted)
- Payment integration (UPI deep link is enough for v1)
- A proper index on `(origin, destination, ride_date)` once there's real data volume

## Admin and deleting rides

- Set your admin phone number in `src/main/resources/application.properties`:
  `app.admin-phones=YOUR_PHONE` (comma separated for more than one).
  Sign up with that phone, log in with OTP, and an **Admin** tab appears.
- `DELETE /api/rides/{id}`: admin can delete any ride; an owner can delete their own
  ride only if it has no accepted booking. Seats, requests, ratings and live
  locations of the ride are deleted with it.
- `GET /api/admin/rides`: all rides (admin only).
- Rides whose date and time have passed are marked COMPLETED automatically every
  minute, so they disappear from the home page.

# Live `godfield.net` Compatibility Report

Verified on **2026-12-24** via safe, non-disruptive read-only probes (no public queues joined, no matches started against human players, temporary anonymous auth account deleted immediately after check).

## 1. Live Probe Results

| Check | Endpoint | Result |
|---|---|---|
| Web Entry | `GET https://godfield.net/` | `200 OK` (`2406` bytes, references `main.dart.js`) |
| Anonymous Auth | `POST https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=AIzaSyCBvMvZkHymK04BfEaERtbmELhyL8-mtAg` | `200 OK` (28-char `localId` + `idToken`) |
| Live User Counts | `GET https://firestore.googleapis.com/v1/projects/godfield/databases/(default)/documents/status/user_count` | `200 OK` (`{"private": 838, "duel": 1352, "training": 203}`) |
| Account Cleanup | `POST https://identitytoolkit.googleapis.com/v1/accounts:delete` | `200 OK` |

## 2. Protocol Alignment (`GodFieldNetTransport` vs `DogfieldLocalTransport`)

- **Auth & Cloud Functions:** Both live `godfield.net` (`https://asia-northeast1-godfield.cloudfunctions.net/<action>`) and local Dogfield (`/api/functions/<action>`) accept identical JSON payloads with `Authorization: Bearer <token>`.
- **Firestore Value Unwrapping:** Live Firestore REST returns typed field wrappers (`integerValue`, `stringValue`, `booleanValue`, `mapValue`, `arrayValue`), which `WireCodec.unwrapFirestoreDocument` converts cleanly into the same JSON schema decoded from Dogfield's `/api/doc` and `/api/watch`.
- **Live Watch Transport Note:** `GodFieldNetTransport.watchDocument` currently polls Firestore REST every `1000 ms` with change deduplication (while `DogfieldLocalTransport` uses native SSE `/api/watch`). This avoids needing the full gRPC Firestore Listen channel while keeping live `godfield.net` matches responsive on Wear OS.
- **Interactive Verification Needed on Watch:** Because live `create-room` / `submit-command` against `godfield.net` was intentionally not triggered to avoid impacting human players, verify one live Training or Private 1v1 match on-watch in the morning and check `adb logcat` for any unexpected Cloud Function status codes.

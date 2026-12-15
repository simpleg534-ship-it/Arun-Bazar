# Arun Bazaar — Firebase Backend Setup & Deployment Guide (`apbazaar-9c3e3`)

## 1. Environment Inspection Summary

- **Existing Firebase Project:** `apbazaar-9c3e3` (Project Number `163607042330`, Android Package `com.arunbazaar`, Owner `dekekama70@gmail.com`).
- **Provisioning Identity Observed:** The AI Studio session runs under `simpleg534@gmail.com`, and the local container `firebase` CLI (`15.35.0`) has no cached OAuth tokens (`No OAuth tokens found`). Because `simpleg534@gmail.com` is not an authorized member/admin on `apbazaar-9c3e3`, automated provisioning calls (`ProvisionFirebase`) fail with permission/access errors.
- **No New Project Created:** `.firebaserc` is bound directly to `apbazaar-9c3e3`.
- **Android `google-services.json`:** Configured at `app/google-services.json` for project `apbazaar-9c3e3` (`com.arunbazaar`).
- **Local Verification Completed:** `firestore.rules` was validated against `firestore.test.js` on the local Firestore Emulator (`127.0.0.1:8085`).

---

## 2. Granting IAM Permissions (If You Want Automated AI Studio Provisioning)

If you want the AI Studio account (`simpleg534@gmail.com`) to provision/inspect `apbazaar-9c3e3` via `ProvisionFirebase`, sign into Google Cloud IAM as `dekekama70@gmail.com`:

1. Open **Google Cloud Console -> IAM & Admin -> IAM** for project `apbazaar-9c3e3`.
2. Click **Grant Access**.
3. Enter the principal: `simpleg534@gmail.com` (the AI Studio session Google account).
4. Assign the minimum required roles:
   - `roles/firebase.admin` (**Firebase Admin**) — manage Firebase apps, Firestore, Auth, Rules, and App Check
   - `roles/serviceusage.serviceUsageAdmin` (**Service Usage Admin**) — inspect/enable required Firebase APIs
   - `roles/datastore.owner` (**Cloud Datastore Owner**) — manage Firestore databases & indexes
   - `roles/cloudfunctions.admin` (**Cloud Functions Admin**) — only if deploying Cloud Functions via that account

Alternatively, keep ownership strictly with `dekekama70@gmail.com` and run the CLI steps below from your local machine.

---

## 3. Manual Firebase Console Setup (`apbazaar-9c3e3`)

Sign in to [Firebase Console](https://console.firebase.google.com/project/apbazaar-9c3e3) as `dekekama70@gmail.com`:

1. **Android App (`com.arunbazaar`)**
   - Verify Android App ID `1:163607042330:android:8f94375cb0ef408193b4a3` exists under **Project Settings -> Your apps**.
   - Add the debug SHA-1 (`9A:68:52:2B:38:6E:0C:FF:8E:9B:80:06:0A:59:85:19:F0:27:B2:E9`) and SHA-256 (`F7:D2:5C:D3:18:09:DD:C5:C5:4F:8D:DB:21:C7:F1:8C:7C:39:8D:06:15:05:7F:51:76:AD:D0:7A:AB:BC:2A:AD`) if testing with the AI Studio debug keystore.
   - Download **`google-services.json`** and place it at `app/google-services.json`.

2. **Firebase Authentication**
   - Go to **Build -> Authentication -> Sign-in method**.
   - Enable **Email/Password**, **Phone**, and **Google** (ensure Web Client ID matches `163607042330-tlbksiepg2m60vp08mc4u1q4637kqp98.apps.googleusercontent.com`).

3. **Cloud Firestore**
   - Go to **Build -> Firestore Database**.
   - If not already created, create the `(default)` database in Production mode (choose `asia-south1` or your preferred region).

4. **Firebase App Check**
   - Go to **Build -> App Check -> Apps -> `com.arunbazaar`**.
   - Register **Play Integrity** for release builds and register a **Debug token** for emulator/development builds.

5. **Firebase Cloud Messaging (FCM)**
   - Verify **Cloud Messaging API (V1)** is enabled in **Project Settings -> Cloud Messaging**.

6. **Billing Plan (for Cloud Functions v2)**
   - Cloud Functions v2 require the **Blaze (Pay-as-you-go)** plan on `apbazaar-9c3e3`.

---

### 4. Configure Admin Settings, Authorization Code & Deploy Rules / Functions

1. In Firebase Console (**Firestore Database**):
   - Create/update document **`appConfigPortal/adminSettings`** with Boolean field **`adminPortalEnabled`** (`true` to show the Admin Portal entry on the four-portal Welcome Screen; `false` to hide only the Admin Portal entry).
   - Keep **`appConfig/adminSettings`** separate with Boolean field **`adminRegistrationEnabled`** (`true` to show Admin Registration and allow new admin sign-ups; `false` to hide Admin Registration and block new sign-ups while keeping Admin Login active).
   - Create/update document **`settings/security`** with string field **`verificationCode`** containing your Admin Authorization Code (at least 4 characters; 8+ recommended).
2. Run these commands locally as `dekekama70@gmail.com` from the repository root:

```bash
# 1. Authenticate Firebase CLI as project owner
firebase login

# 2. Select existing project (already configured in .firebaserc)
firebase use apbazaar-9c3e3

# 3. Deploy Firestore security rules (enables server-verified first-admin bootstrap even on Spark plan), indexes & Storage rules
firebase deploy --only firestore:rules,firestore:indexes,storage --project apbazaar-9c3e3

# 4. Install Cloud Functions dependencies, store Razorpay API secrets, and deploy Cloud Functions to asia-south1 (requires Blaze plan)
npm --prefix functions install
firebase functions:secrets:set RAZORPAY_KEY_ID --project apbazaar-9c3e3
firebase functions:secrets:set RAZORPAY_KEY_SECRET --project apbazaar-9c3e3
firebase deploy --only functions --project apbazaar-9c3e3
```

---

## 5. Cloudinary Configuration Check

- **Upload Cloud Name:** `arun_bazaar` (returns CDN `secure_url`s under `https://res.cloudinary.com/nm8b52yz/image/upload/...`, which is accepted alongside `arun_bazaar` in `firestore.rules` and `functions/index.js`)
- **API Key:** `642152279748911` (sent in multipart form data; required by `arun_bazaar_unsigned`)
- **Unsigned Upload Preset:** `arun_bazaar_unsigned` (verified live unsigned upload succeeds)
- In the Cloudinary Dashboard (**Settings -> Upload -> Upload presets -> `arun_bazaar_unsigned`**):
  - Confirm Signing Mode is **Unsigned**.
  - Restrict allowed formats to `jpg,jpeg,png,webp`.
  - Set maximum file size (e.g., `5 MB`) and restrict folders to `arun_bazaar/products` and `arun_bazaar/profiles` (or base folder `arun_bazaar`).
  - Never place the Cloudinary API Secret in Android code or `.env`.

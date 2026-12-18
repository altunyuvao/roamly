<div align="center">

<img src="app/src/main/res/drawable-nodpi/roamly_mascot.webp" alt="Roamly mascot: a friendly travel robot holding a compass and a glowing map." width="220" />

<br>
<br>

**An Android travel companion that plans your trip with a team of AI agents, finds travel buddies heading to the same city and keeps your budget in check.**

<br>

![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Supabase](https://img.shields.io/badge/Supabase-Auth%20%C2%B7%20DB%20%C2%B7%20Edge-3ECF8E?style=for-the-badge&logo=supabase&logoColor=white)
![Gemini](https://img.shields.io/badge/Gemini-Flash--Lite-8E75B2?style=for-the-badge&logo=googlegemini&logoColor=white)
![Firebase](https://img.shields.io/badge/FCM-Push-FFCA28?style=for-the-badge&logo=firebase&logoColor=black)
![License](https://img.shields.io/badge/License-MIT-2F6F3E?style=for-the-badge)

**[✨ Features](#-features)** · **[🧠 How It Works](#-how-it-works)** · **[🏗️ Architecture](#%EF%B8%8F-architecture)** · **[🔐 Security](#-security-and-privacy)** · **[🚀 Getting Started](#-getting-started)** · **[🗺️ Roadmap](#%EF%B8%8F-roadmap)**

</div>

---

## 📖 About

<img src="docs/play-store-icon-512.png" align="right" width="140" alt="Roamly logo" />

Planning a trip usually means a dozen tabs: a blog for sights, a map for distances, a spreadsheet for expenses and a chat group to find someone to go with. Generic AI itineraries make it worse, because they happily invent places that do not exist.

**Roamly** puts all of it in one app. You create a trip, and a small team of agents builds a day-by-day plan from **real places** found on OpenStreetMap and Wikipedia. Every plan is checked by a validator before you see it, and every place can be shown on the map. Around the plan you get a travel assistant you can chat with, a budget and expense tracker, live weather, and a way to meet other travellers going to the same city on the same dates.

> The app's interface is in Turkish. AI plans and assistant replies are in Turkish too. It is a personal project and is not published on Google Play.

<br clear="right" />

---

## ✨ Features

<table>
  <tr>
    <td width="50%" valign="top">

### 🧳 Trips and AI plans
- Create trips with destination, dates, budget level and notes
- **Day-by-day AI plan** with morning, afternoon and evening parts (up to 14 days)
- **Regenerate a single day** with your own instruction
- Plan places are **verified against real data**, unverifiable suggestions are flagged
- **Interactive map** of the plan, with a search box and dark map style
- Weather forecast for the trip dates

</td>
    <td width="50%" valign="top">

### 🤖 Trip assistant
- Chat about your trip: what to see, what to eat, how to get around
- **Knows your plan, budget and spending**
- Proposes plan changes as a card with **Apply / Dismiss**. Nothing is saved without your confirmation
- Daily request limit per user

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

### 💸 Budget and expenses
- Budget per category (food, transport, stay, activities, shopping, other)
- Expenses in TRY, EUR, USD and GBP
- AI spending suggestions per category
- The planner respects your budget level

</td>
    <td width="50%" valign="top">

### 👥 Travel buddies and chat
- Opt in to **"looking for a buddy"** per trip
- Matches travellers going to the **same city on overlapping dates**
- Private messaging, only between matched buddies
- **Push notifications** for new messages, tapping one opens that chat
- **Block and report** from any conversation

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

### 🌍 Discover
- Country cards with a landmark photo and a country filter
- Destination recommendations ranked by **your interests**
- City search with photos
- Concert and event ideas for your trip (AI + web search, clearly marked as unverified)

</td>
    <td width="50%" valign="top">

### 👤 Account and experience
- Email sign-up with **confirmation link** that opens the app, plus password reset
- Profile with **photo upload**, interests and travel style
- **System, light and dark theme**
- In-app privacy policy and **delete my account and data**
- Animated Roamly loader instead of spinners

</td>
  </tr>
</table>

---

## 🧠 How It Works

### From trip to plan

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant A as Roamly (Android)
    participant F as Edge Function<br/>generate-trip-plan
    participant O as Orchestrator and agents
    participant G as Gemini
    participant D as Supabase DB

    U->>A: Taps "Create AI plan"
    A->>F: trip id (+ places fetched by the phone), with the user's session token
    F->>F: Verify the user, check the daily limit
    F->>O: Trip, interests and budgets
    O->>O: Places agent: real places (cache, OpenStreetMap, Wikipedia)
    O->>G: Planner agent: structured JSON plan
    G-->>O: Days with morning, afternoon, evening
    O->>O: Validator checks the plan, Planner fixes problems (max 2 rounds)
    O->>O: Geocoder gives every place coordinates
    O-->>F: Plan text, structured plan and warnings
    F-->>A: Response
    A->>D: Save the plan
    A-->>U: Plan screen and map
```

### The agents

Each agent is a separate TypeScript module in `supabase/functions/_shared/agents/`. Only two of them call Gemini. The rest are plain code, so they are fast, free and testable.

| Agent | Job | Uses Gemini |
|---|---|---|
| **Orchestrator** | Routes the request, decides when to retry, enforces time and call budgets | No |
| **Places** | Finds real places for the city: cache, then OpenStreetMap, then Wikipedia | No |
| **Budget** | Turns budget level and user budgets into daily limits | No |
| **Planner** | Writes the plan as strict JSON | **Yes** |
| **Validator** | Checks the plan: day count, empty or overloaded days, duplicate places, unverified places | No |
| **Geocoder** | Puts every planned place on the map | No |
| **Trip Assistant** | Answers questions and proposes plan changes | **Yes** |

The Validator sends structured feedback back to the Planner. The Orchestrator allows at most **two** correction rounds and keeps the previous plan if a correction makes it worse. More details are in [`supabase/README-agents.md`](supabase/README-agents.md).

### Real places, even when a service is down

The public OpenStreetMap server (Overpass) is often overloaded, so Roamly does not depend on it:

| Step | What happens |
|---|---|
| 1. City cache | Places found once for a city are saved for 30 days, so the next plan skips every lookup |
| 2. The phone asks OpenStreetMap | The Edge Function returns the query, the phone runs it and sends the raw result along |
| 3. The server asks OpenStreetMap | Used when the phone could not reach it |
| 4. Wikipedia geosearch | Fallback when OpenStreetMap returns too few places, ranked by page views and filtered for noise |

### Built to respect the AI quota

| Technique | Effect |
|---|---|
| Per-user daily limit (plans and assistant messages) | One account cannot use up the shared Gemini quota |
| Only two agents call Gemini | Everything else is rule-based |
| City place cache | Fewer lookups, faster plans |
| Retry only on server errors | A full quota is not hammered |

---

## 🏗️ Architecture

```mermaid
flowchart LR
    subgraph Device["📱 Android app"]
        UI["Compose screens<br/>home · trips · plan · map · chat · assistant"]
        VM["ViewModels<br/>Hilt · StateFlow"]
        RP["Repositories<br/>Auth · Trips · AI plan · Chat"]
        UI --> VM --> RP
    end

    subgraph Supabase["☁️ Supabase"]
        AUTH["Auth<br/>email + PKCE"]
        DB[("Postgres<br/>Row Level Security")]
        ST["Storage<br/>avatars"]
        EF["Edge Functions<br/>generate-trip-plan · trip-assistant<br/>get-trip-events · send-push"]
    end

    GEM["🤖 Gemini"]
    OSM["🗺️ OpenStreetMap · Wikipedia · Photon"]
    WX["⛅ Open-Meteo"]
    FCM["🔔 Firebase Cloud Messaging"]

    RP --> AUTH
    RP --> DB
    RP --> ST
    RP -- "JWT" --> EF
    RP --> OSM
    RP --> WX
    EF -- "secret API key" --> GEM
    EF --> OSM
    DB -- "new message trigger" --> EF
    EF -- "service account" --> FCM
    FCM --> Device
```

The app follows a clean split: `ui` (Compose screens and ViewModels), `domain` (repository interfaces), `data` (Supabase and HTTP implementations), `model`, `navigation`, `push` and `di`.

### Data model

| Table | Purpose |
|---|---|
| `profiles` | Name, username, photo, bio, city, travel style, budget preference |
| `user_interests` | The user's interests, used to rank destinations |
| `trips` | Destination, dates, budget level, notes, `looking_for_buddy` flag |
| `trip_plans` | The saved plan: text and structured JSON with places and reference places |
| `trip_budgets` / `trip_expenses` | Category budgets and expenses |
| `trip_buddies` | Buddy matching, a database function finds travellers with the same city and overlapping dates |
| `messages` | Buddy messages, readable only by sender and recipient |
| `user_blocks` / `user_reports` | Blocking and reporting |
| `ai_usage` | Per-user daily AI counter, reachable only through a database function |
| `device_tokens` | Push addresses, reachable only through two database functions |
| `place_cache` | City place cache, readable only by the server |
| Storage: `avatars` | Profile photos, each user writes only to their own folder |

Every table has **Row Level Security** enabled. Tables that only the server may touch (`ai_usage`, `device_tokens`, `place_cache`, `user_reports`) have no client policies at all.

---

## 🔐 Security and Privacy

- **No AI key in the app.** The Gemini key lives in Supabase secrets. The app only calls Edge Functions with the user's session token.
- **Authenticated functions.** `generate-trip-plan`, `trip-assistant` and `get-trip-events` reject anonymous calls. `send-push` has JWT verification off on purpose and checks a shared secret header instead.
- **Row Level Security** on every table. Users reach only their own rows, or, for messages, only conversations they are part of.
- **Chat safety.** Only matched buddies can write to each other. Blocking removes the conversation for both sides and stops new messages. Reports are write-only for users.
- **Plan changes need consent.** The assistant only proposes changes. The server never saves them without the user tapping Apply.
- **Daily limits** are enforced atomically in Postgres (`consume_ai_quota`).
- **No secrets in Git.** `local.properties`, `google-services.json` and signing keys are git-ignored. The push webhook secret is a placeholder in the SQL file.
- **Safe logs.** Agent traces record what each agent did, never API keys, tokens or message text.
- **Your data, your call.** Settings has a privacy policy and **Delete my account and data**, which removes everything. The policy is also in [`docs/gizlilik-politikasi.md`](docs/gizlilik-politikasi.md).

> Event suggestions come from an AI web search and are not verified. The app says so on the screen.

---

## 🛠️ Tech Stack

| Layer | Technology |
|---|---|
| Android app | Kotlin 2.2, Jetpack Compose, Material 3, Navigation Compose, Hilt, Coroutines and Flow |
| Backend | Supabase Auth (PKCE), Postgres with RLS, Storage, Edge Functions (Deno, TypeScript) |
| AI | Google Gemini (`gemini-3.1-flash-lite`) with a JSON schema |
| Maps and places | MapLibre, OpenStreetMap (Overpass), Wikipedia geosearch, Photon geocoder |
| Weather and city search | Open-Meteo |
| Images | Coil 3 |
| Notifications | Firebase Cloud Messaging (HTTP v1), `pg_net` database trigger |
| Testing | JUnit (app), Node test runner (agents and push) |

Android: `minSdk 26`, `targetSdk 36`.

---

## 📁 Project Structure

```text
roamly/
├── app/src/main/java/com/roamly/app/
│   ├── ui/                  # Screens and ViewModels: home, trips, aiplan, map, chat, assistant, profile, settings
│   │   └── components/      # RoamlyLoader, bottom bar, city photo
│   ├── data/                # Repository implementations, HTTP helpers, OSM fetcher
│   ├── domain/repository/   # Repository interfaces
│   ├── model/               # Plain data classes
│   ├── navigation/          # NavHost, routes, session state
│   ├── push/                # Firebase messaging service and token registration
│   └── di/                  # Hilt modules
├── app/src/test/            # App unit tests
├── supabase/
│   ├── functions/
│   │   ├── generate-trip-plan/   # Plan and single-day generation
│   │   ├── trip-assistant/       # Chat and plan-change proposals
│   │   ├── get-trip-events/      # Event ideas (Gemini + web search)
│   │   ├── send-push/            # Sends message notifications
│   │   └── _shared/agents/       # The agents
│   ├── migrations/               # SQL scripts
│   └── tests/                    # Agent and push tests
└── docs/                    # Privacy policy, store icon
```

---

## 🚀 Getting Started

### Prerequisites

- Android Studio with JDK 17 or newer
- A [Supabase](https://supabase.com) project
- A [Gemini API key](https://aistudio.google.com/apikey)
- Optional: a Firebase project, for push notifications
- Node 22.18 or newer, to run the server tests

### 1. Clone

```bash
git clone https://github.com/altunyuvao/roamly.git
cd roamly
```

### 2. Local configuration

Create `local.properties` in the project root (it is git-ignored) and add your Supabase values:

```properties
SUPABASE_URL=https://<your-project>.supabase.co
SUPABASE_PUBLISHABLE_KEY=<your-publishable-key>
```

The publishable key is public by design and protected by Row Level Security.

### 3. Database

In the Supabase **SQL Editor**, run the scripts in `supabase/migrations/`:
`trip_buddies.sql`, `trip_budgets.sql`, `trip_expenses.sql`, `messages.sql`, `safety_and_limits.sql`, `places_cache.sql` and `push_notifications.sql`.

> The core tables `profiles`, `user_interests`, `trips` and `trip_plans` were created in the Supabase dashboard and do not have scripts yet. They are on the [roadmap](#%EF%B8%8F-roadmap).
>
> `push_notifications.sql` contains the placeholder `__WEBHOOK_SECRET__`. Replace it with a long random value before running, and save the same value as the `PUSH_WEBHOOK_SECRET` secret.
>
> In Authentication, add `com.roamly.app://auth-callback` to the redirect URLs so confirmation and reset links open the app.

### 4. Edge Functions

Add the secrets (Dashboard → **Edge Functions → Secrets**, or `supabase secrets set`):

| Secret | Used for |
|---|---|
| `GEMINI_API_KEY` | Plans, assistant, events |
| `FCM_SERVICE_ACCOUNT` | Firebase service account JSON, for push (optional) |
| `PUSH_WEBHOOK_SECRET` | Authenticates the database trigger to `send-push` |

Then deploy the four functions:

```bash
supabase functions deploy generate-trip-plan
supabase functions deploy trip-assistant
supabase functions deploy get-trip-events
supabase functions deploy send-push --no-verify-jwt
```

### 5. Push notifications (optional)

Create a Firebase project, add the Android app `com.roamly.app`, download `google-services.json` and place it at `app/google-services.json`. Without the file the app still builds, just without push.

### 6. Run and test

```bash
./gradlew :app:installDebug              # run on a device or emulator
./gradlew :app:testDebugUnitTest         # app unit tests
node --test supabase/tests/agents.test.ts supabase/tests/push.test.ts   # server tests
```

---

## 🗺️ Roadmap

- [x] Multi-agent trip planner with a validator and correction rounds
- [x] Real places from OpenStreetMap and Wikipedia, with a city cache
- [x] Trip assistant with confirm-before-save plan changes
- [x] Budget and expenses
- [x] Travel buddies, chat, block and report
- [x] Push notifications for new messages
- [x] Dark mode, profile photos, account deletion
- [ ] Verified event data from a real events provider
- [ ] One migration file for the whole database, including the core tables
- [ ] Screen-level UI tests
- [ ] English interface
- [ ] Offline access to a saved plan
- [ ] Google Play release

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).

---

## 👩‍💻 Developer

<div align="center">

<img src="docs/play-store-icon-512.png" width="90" alt="Roamly logo" />

<a href="https://github.com/altunyuvao"><img src="https://img.shields.io/badge/GitHub-181717?style=for-the-badge&logo=github&logoColor=white" alt="GitHub" /></a>

<br>
<br>

### 🧭 Plan smarter. Travel together. Roam freely.

</div>

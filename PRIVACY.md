# Privacy

GrandmaLauncher is built to be private by default.

- **No accounts, no analytics, no ads, no crash reporting.**
- **Settings stay on the phone** (app-private storage).
- **Contacts** are read only on the phone, to search them and to show contact buttons. They are never sent anywhere.
- **Notifications**: the notification listener only records *which apps* have notifications, in memory,
  to show the green dot. Notification content is never read, stored or sent.

## Network

The only network requests go to [Open-Meteo](https://open-meteo.com/) (open-source weather API, no API key):

| Request | Data sent |
|---------|-----------|
| Weather (`api.open-meteo.com`) | Latitude/longitude **rounded to 2 decimals (≈1 km)** |
| City search (`geocoding-api.open-meteo.com`) | The city name you type, and the app language |

Once a day (if *Automatic updates* is on, or when you tap *Check now*) the app also asks
**GitHub** (`api.github.com`) for the latest release of GrandmaLauncher and, if there is a newer one, downloads
the APK from GitHub. No personal data is sent, only a standard HTTPS request.

Weather requests happen at most every 30 minutes, only while the home screen is in use, and only if the
weather is enabled (Settings → Weather). Open-Meteo's own privacy policy: https://open-meteo.com/en/terms

## Location

Location is used only for the weather, only if you grant the *approximate location* permission, and only to
compute the rounded coordinates above. You can type a city instead and deny the permission.

# GrandmaLauncher

**Una schermata Home per Android semplice e a caratteri grandi, per anziani e per chi vuole un launcher senza fronzoli.**

[🇬🇧 Read in English](README.md)

GrandmaLauncher sostituisce la schermata principale di Android con pochi pulsanti grandi (due per riga),
testo grande e un'intestazione che risponde alle domande di tutti i giorni: *che ore sono, che giorno è,
quanta batteria resta, che tempo fa?*

## Funzioni

- **Intestazione**: ora (24h), data per esteso ("Martedì 8 dicembre 2026"), batteria con indicatore di
  carica (rossa quando è bassa) e **meteo** della località: icona, temperatura attuale, minima e massima del giorno.
- **Pulsanti grandi, due per riga**: Telefono, WhatsApp, Cerca, Messaggi, Internet, Foto, Fotocamera,
  Tutte le app, SOS. Ogni pulsante predefinito si può attivare o disattivare. Aprono le app *predefinite*
  del telefono, e se un'app non è installata il pulsante viene nascosto.
- Se i pulsanti sono dispari, **l'ultimo occupa tutta la larghezza**. Il pulsante **Impostazioni** è sempre l'ultimo.
- **Pulsanti personalizzati**: qualsiasi app installata, oppure un **contatto** (con foto) da chiamare con un tocco.
- **Pallino verde** sul pulsante quando l'app ha notifiche da leggere.
- **Cerca**: un solo campo per Google, contatti (chiama / apri) e app.
- **Tutte le app**: elenco verticale grande, con ricerca che ignora maiuscole e accenti.
- **Pulsante SOS**: chiama un numero preimpostato, sempre dopo una conferma.
- **Temi** pensati per chi vede poco: Chiaro, Scuro, Alto contrasto (giallo su nero).
  **Dimensione del testo**: Normale, Grande, Molto grande.
- Vibrazione al tocco, conferma facoltativa prima di aprire un'app (le chiamate chiedono sempre conferma).
- **Lingue**: italiano, inglese, spagnolo, francese, tedesco.
- **Aggiornamenti automatici** una volta al giorno dalle release di questo repository (le impostazioni restano). La versione è indicata nelle Impostazioni.
- Leggero: niente Google Play Services, niente tracciamenti né pubblicità, circa 1,5 MB.

## Scaricare e installare

Scarica l'APK più recente dalla pagina [**Releases**](https://github.com/giovannidad/GrandmaLauncher/releases/latest).

1. Scarica `GrandmaLauncher-x.y.z.apk` sul telefono e aprilo (consenti *installa app sconosciute*).
2. Apri GrandmaLauncher → **Impostazioni** (ultimo pulsante) → **Launcher predefinito**.
3. Nelle Impostazioni attiva anche:
   - **Accesso alle notifiche**: serve per il pallino verde;
   - **Permesso chiamate**: chiamate dirette a contatti e SOS;
   - **Meteo → Usa la posizione attuale**, oppure scrivi una città;
   - **Aggiornamenti → Consenti l'installazione degli aggiornamenti**, così il launcher si aggiorna da solo.
4. Per ingrandire il testo anche nelle *altre* app: Impostazioni → **Caratteri di tutte le app**.

Serve Android 8.0 (API 26) o successivo.

## Privacy

Nessuna statistica, nessun account. Il traffico di rete si limita alla richiesta meteo a
[Open-Meteo](https://open-meteo.com/), che riceve coordinate arrotondate a circa 1 km o la città che scrivi, e al
controllo giornaliero degli aggiornamenti su GitHub. Vedi [PRIVACY.md](PRIVACY.md).

## Compilare

```bash
git clone https://github.com/giovannidad/GrandmaLauncher.git
cd GrandmaLauncher
./gradlew assembleDebug
```

Servono JDK 17+ e Android SDK. Dettagli in [CONTRIBUTING.md](CONTRIBUTING.md).

## Licenza

Software libero, distribuito con licenza **GNU GPL v3.0 o successiva**. Vedi [LICENSE](LICENSE).
Dati meteo di [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0).

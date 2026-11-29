# Tema 4 – Tracker personal de autobuz

Aplicația Java permite alegerea unei linii, a sensului și a stației din datele CTP Cluj. ESP32-C3 arată prin LED cât de aproape este vehiculul urmărit. La apăsarea butonului BOOT, aplicația afișează confirmarea de urcare.

## Arhitectură

Java preia liniile și stațiile prin API-ul REST CTP. Pozițiile vin de la RabbitMQ, de pe exchange-ul `cluj.vehicles`, printr-o coadă proprie, temporară și exclusivă. Java publică starea vehiculului prin MQTT, iar ESP32-C3 o preia și comandă LED-ul. Confirmarea de la BOOT parcurge drumul invers, prin același broker MQTT.

Java filtrează vehiculele după `route_id` și `trip_id` și păstrează ultima poziție raportată pentru fiecare vehicul. La primirea unei actualizări eligibile, elimină pozițiile mai vechi de 90 de secunde și selectează vehiculul cu distanța minimă până la stație. Distanța este calculată în linie dreaptă cu formula Haversine.

## Mesaje MQTT

Brokerul cursului este `control.aut.utcluj.ro:11188`. Mesajele sunt text, cu QoS 1 și fără retain.

| Topic | Direcție | Mesaj |
| --- | --- | --- |
| `ssatr/vrajotis-iannis/tracker/state` | Java → ESP32-C3 | `DEPARTE`, `APROAPE` sau `LA_STATIE` |
| `ssatr/vrajotis-iannis/tracker/confirm` | ESP32-C3 → Java | `URCAT` |

| Stare | Distanță afișată | LED albastru |
| --- | --- | --- |
| `DEPARTE` | Peste 500 m | Stins |
| `APROAPE` | 101–500 m | Clipește, schimbând starea la fiecare 250 ms |
| `LA_STATIE` | 0–100 m | Aprins continuu |

## Taskuri FreeRTOS și buton

- **`tracker-led`** primește ultima stare dintr-o coadă cu un singur loc și actualizează LED-ul de pe GPIO 8. LED-ul este activ pe `LOW`.
- **`tracker-button`** așteaptă o notificare de la întreruperea butonului BOOT de pe GPIO 9. Întreruperea se declanșează pe front descendent și doar notifică taskul. Taskul publică `URCAT` și elimină notificările repetate din intervalul de 200 ms folosit pentru debouncing.

Callback-ul MQTT pune starea în coadă, astfel încât semnalizarea să fie gestionată de taskul LED. Confirmarea apare în consola Java, iar urmărirea continuă până la apăsarea tastei Enter în consolă.

## Configurare și rulare

### ESP32-C3

1. Deschide [esp32_tracker.ino](esp32_tracker/esp32_tracker.ino) în Arduino IDE. Folosește pachetul **esp32 by Espressif Systems 3.3.x**.
2. Completează local `WIFI_SSID` și `WIFI_PASSWORD` în [config.h](esp32_tracker/config.h), pentru o rețea de 2,4 GHz. Păstrează `STUDENT` sincronizat cu prefixul topicurilor din Java.
3. Selectează **ESP32C3 Dev Module**, activează **USB CDC On Boot**, alege portul COM și apasă **Upload**.
4. Deschide **Serial Monitor** la **115200 baud**. La conectare, placa afișează abonarea la topicul de stare.

### Java

1. Deschide [aplicatie-java/pom.xml](aplicatie-java/pom.xml) ca proiect Maven în IntelliJ și folosește un JDK 17 sau mai nou.
2. În **Run → Edit Configurations**, configurează clasa principală `demo.fanout.CtpLinesTest`. La **Environment variables**, setează local `RABBITMQ_PASSWORD` cu parola contului de laborator. Aplicația folosește utilizatorul `student` și brokerul RabbitMQ `control.aut.utcluj.ro:11156`.
3. Rulează `CtpLinesTest` și introdu cheia API CTP în fereastra de la pornire. În consolă, tastează indicativul liniei, de exemplu `35`, apoi alege sensul și stația.
4. După mesajul `Urmăresc`, așteaptă o poziție pentru sensul selectat. **Enter** revine la meniul de sensuri. Din acel meniu, **0** revine la lista de linii.

Păstrează cheia API, parolele și configurația locală IntelliJ în afara commiturilor. Profesorul poate introduce propriile date de acces când rulează aplicația.

## Test cap-coadă

Alege o linie cu vehicule active, un sens și o stație. Verifică dacă în consola Java apar vehiculul ales, distanța și starea. Aceeași stare trebuie să apară în Serial Monitor, iar LED-ul să reacționeze conform tabelului. Apasă scurt **BOOT** în timpul urmăririi și caută în Java mesajul `Confirmare primită de la ESP32: URCAT`. Apasă **Enter** în consola Java pentru a reveni la meniul de sensuri.

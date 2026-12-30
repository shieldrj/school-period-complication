# School Period Complication

Wear OS Galaxy Watch complication and companion watch app that displays real-time school bell schedules, active periods, and period countdowns.

## Features

- **Wear OS Complication:** Shows current period (e.g. `P1`, `P2`, `Ntr`, `Lunch`) and countdown timers directly on your watch face.
- **Support for Multiple Complication Types:** Short Text, Ranged Value (progress ring), Long Text, and Icon.
- **The whole school day, for two watch faces:** Sends the day as a metro line or as arcs in the sky, the minutes left and the next stop, to the Next Stop and Foothills faces in `fremont-wellness-watchface`.
- **Daily Bell Schedules** (Periods 1-6, from 8:00 to 4:30; Period 0 and 7 are left out on purpose)**:**
  - **Monday–Thursday:** Regular 55-minute period schedule with 25-minute Advisory, Nutrition, and Lunch.
  - **Friday:** Collaboration schedule with 48-minute periods 1–6, Nutrition, and Lunch, dismissing at 2:53 PM.
- **Interactive Wear OS App:** Full-day schedule viewer with live countdown and period highlighting built with Wear OS Compose Material3.
- **After-Hours Home Air Quality (AirGradient):** Automatically switches the complication to calibrated home PM2.5 (`µg/m³`) on weekdays from 5:30 PM to 6:00 AM, all weekend, and on school breaks, refreshing every 15 minutes. Tapping the complication during those hours opens a full Home Air view (PM2.5, CO₂, temperature, humidity, TVOC, and NOx) with a button to view the bell schedule anytime.
  - Configure your private AirGradient Cloud API token in git-ignored `local.properties` (see `local.properties.example`).


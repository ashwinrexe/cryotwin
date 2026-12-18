# CryoTwin operation audit

This checklist records the original audit before fixes. No application fixes were made during this audit. Browser tests used an isolated H2 backend and a Chromium session. Findings below are marked for later work.

## Operation checklist

| Operation | Result | Evidence |
| --- | --- | --- |
| Initial connection and reconnect | Pass | Browser startup, offline and recovery |
| Zone and sensor selection | Pass | All seeded zones and nodes, inspector and chart |
| Expand and exit floorplan | Pass | Button and Escape |
| Pause, resume, 1x/2x/5x | Pass | Controls and frozen/resumed readings |
| Add sensor | Pass | All five types, occupied tiles, cancel, Escape, cross-tab updates |
| Threshold editing | Pass | Invalid ordering blocked, save and reload |
| Fault dialog | Pass | Zone/type/duration selection, cancel, close, Escape, backdrop, pending and error retry |
| Cooling failure | Pass | Freezer and Chiller compressor stops and temperature rises |
| Door stuck open | Pass | Door opens and clears |
| Power spike | Pass with limitation | Power Room critical incident and timed expiry; see BUG-01 |
| Packet drop | Pass | Power Room sensors go offline and recover |
| Multiple faults and clear | Pass | Simultaneous faults, individual clear and clear all |
| Duplicate fault | Pass | Duplicate blocked |
| Incident feed | Pass | Severity filter, selection, acknowledgement and resolution |
| CSV export | Pass | Download and severity-filtered content |
| Replay | Pass with limitation | Window validation, empty results, load, last five minutes, play/pause, seek, markers and severity transitions; see BUG-02 |
| Responsive layout | Pass | 360, 768, 1024 and 1366 px checked for page overflow and node overlap in the tested layout |
| Sensor API | Pass with limitation | Create, edit, occupied-tile conflict and delete checked. Move/delete are API operations and have no dedicated page controls |
| Backend rules and persistence | Pass | H2 JUnit suite and package build |

## Follow-up fixes

### BUG-01 — Fault target validation differs between UI and API

The dialog blocks a power spike in Loading Dock because it has no power probe. The isolated API accepted the same injection with HTTP success. No power sensor exists there to show the spike. The dialog also permits cooling failure in zones without compressors and door faults in zones without door sensors. Cooling in Loading Dock and door stuck open in Power Room were accepted in isolated checks.

The API and dialog now check installed probes at injection time. Cooling, door and power faults require a matching probe. Packet drop requires a nonempty zone.

### BUG-02 — Deleted sensors disappear from historical visualization

An isolated test created a sensor, recorded readings, deleted it and queried replay. The replay response retained the deleted sensor's readings, while the current sandbox omitted the sensor. The replay UI builds its sensor list from the current sandbox, so the historical node cannot be rendered. Historical sensor position and thresholds also come from current metadata.

New readings preserve the label, position and thresholds. Replay reconstructs devices from recorded configurations, including retired sensors. Legacy rows use estimated metadata until retention removes them.

## Original audit verification

- `cd frontend && npm run test:e2e` — 10 passed (1.2m).
- `cd frontend && npm run typecheck && npm run build` — passed, Vite production build succeeded.
- Maven verification with the H2 dev profile in an isolated backend copy — 11 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS.
- Fault dialog matrix — 16 zone/type combinations inspected. One combination was disabled in the UI.
- PostgreSQL deployment, real cloud cold starts, and long-running load were not tested in this audit.

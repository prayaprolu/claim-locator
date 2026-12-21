# Reference data

`service_zones.geojson` and `repairers.csv` are committed **exactly as supplied** by the business
(SHA-256 recorded below). They are never edited by hand: every correction happens in code
(`backend/src/main/java/.../data`) and is reported as a data issue at load time.

| File | SHA-256 |
| --- | --- |
| repairers.csv | 9764821bf06573f9f9a06b867b02fd9c497037656745d8f74cdb931dda32250d |
| service_zones.geojson | 98309c6808ccf3478dec989840b6eaa7fb871f43fa737dcdc0837c9288b08d25 |

`sample-addresses.csv` is a small, hand-made address file used for tests, local development and
the "sample" deployment mode. Its coordinates are approximate and it is **not** LINZ data.

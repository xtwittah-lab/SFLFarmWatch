# SFL Farm Watch — χρονόμετρα Sunflower Land, EUR/USD και τιμή FLOWER/USD για Wear OS

> **Ανεπίσημο project θαυμαστή. Δεν σχετίζεται με το Sunflower Land ούτε εγκρίνεται από τους δημιουργούς του.**
> Το όνομα και τα γραφικά του Sunflower Land ανήκουν στους ιδιοκτήτες τους. Εδώ **δεν υπάρχουν γραφικά του παιχνιδιού**:
> τα εικονίδια είναι απλά προσωρινά (δες [docs/CUSTOM_IMAGES.md](docs/CUSTOM_IMAGES.md)). Η εφαρμογή μόνο *διαβάζει* δεδομένα.

Αγγλικά (πλήρη οδηγίες): [README.md](README.md)

## Τι κάνει

Λειτουργεί με ρολόι Wear OS 3+ και κινητό Android.

Εφαρμογή κινητού + εφαρμογή ρολογιού Wear OS που δίνουν **complications** για watchface του Samsung Watch Face Studio (WFS)
ή για επιλογή από το «Προσαρμογή» του ρολογιού:

* **Farm Wood / Gold / Iron / Crimstone** — εικονίδιο + `Ready!` ή αντίστροφη μέτρηση (π.χ. `54m`, `3h 51m`).
* **Farm Iron+Crimstone icons** και **Farm Iron+Crimstone text** — τα δύο μαζί σε 2 θέσεις αντί για 4 (κείμενο = iron, τίτλος = crimstone).
* **EUR/USD** (αριθμός με τίτλο `€/$`) και **EUR/USD with €/$** (ένα κείμενο `€/$ 1.09`).
* **FLOWER/USD** — η τιμή του FLOWER σε δολάρια, 4 δεκαδικά (`0.1167`), τίτλος `FLOWER`.

Πάτημα σε οποιοδήποτε farm complication = άμεσο refresh όλων.

## Ρύθμιση

1. **Farm ID**: ο αριθμός δίπλα στο όνομά σου μέσα στο παιχνίδι. **API key**: προσωπικό κλειδί (μορφή `sfl.…`) για το community API —
   δες τις ρυθμίσεις / Developer options του παιχνιδιού και τα επίσημα docs (https://docs.sunflower-land.com). Χρειάζεται συνήθως VIP και αρκετά υψηλό επίπεδο.
   **Το κλειδί είναι σαν κωδικός: μην το δημοσιεύεις και μην το βάζεις σε κώδικα.**
2. Κάνε build (`./gradlew :mobile:assembleDebug :wear:assembleDebug`) ή πάρε έτοιμα APK. Εγκατάστησε το APK του κινητού στο κινητό
   και το APK του ρολογιού στο ρολόι (π.χ. με **Wear Installer 2** ή `adb`).
3. Άνοιξε την εφαρμογή **SFL Farm Watch** στο κινητό, γράψε API key και farm ID, πάτα **Save + sync now**.
   Πρέπει να δεις `FARM OK`, `FX OK`, `FLOWER OK`.
4. Στο WFS πρόσθεσε layers τύπου Complication (**Short text** για κείμενο, **Small image** για εικονίδιο — όχι «Icon»),
   default provider = Empty, **απενεργοποίησε το «Apply theme colour»** αν θες δικά σου χρώματα. Στο ρολόι: παρατεταμένο πάτημα στο face →
   **Customize** → διάλεξε θέση → **SFL Farm Watch** → το source (π.χ. *Farm Wood (trees)*).

## Πώς υπολογίζονται οι χρόνοι

Το κινητό διαβάζει από το API πότε κόπηκε/σκάφτηκε κάθε δέντρο/πέτρα και υπολογίζει πότε είναι έτοιμο:
βασικός χρόνος (δέντρα 2 ώρες, χρυσός 24, σίδερο 8, crimstone 24) με τα **μόνιμα boosts** (Beaver, Tree Charge, Midas, Pickaxe Shark,
Iron Hustle, Crimstone Clam/Amulet, Fireside Alchemist κ.ά.) και τα **προσωρινά boosts** (Totems, Hourglass, Mole/Badger Shrine) μόνο όσο ισχύουν.
Η αντίστροφη μέτρηση **τρέχει μόνη της στο ρολόι** και γίνεται `Ready!` ακριβώς στην ώρα. Το κινητό συγχρονίζει **κάθε 15 λεπτά**.
**Πάτημα = refresh** με **cooldown 60 δευτερολέπτων** (πάτημα μέσα σε 1 λεπτό ξαναστέλνει μόνο τα ήδη αποθηκευμένα δεδομένα).
Αν το κινητό δεν είναι κοντά εμφανίζεται `↻ phone not reachable` και μένουν τα τελευταία δεδομένα.

## EUR/USD και FLOWER/USD

* **EUR/USD**: περίπου κάθε ώρα και στο πάτημα· πηγές με σειρά: Kraken → Coinbase → Frankfurter (ECB). Χωρίς κλειδί.
* **FLOWER/USD**: κάθε 15 λεπτά και στο πάτημα· πηγές με σειρά: CoinGecko (`flower-2`) → sfl.world (`/api/v1.1/exchange`) → DexScreener. Χωρίς κλειδί.
  Ενδεικτικές τιμές, όχι οικονομική συμβουλή.

## Παράδειγμα (sample face)

![Sample face](docs/images/sample_face.png)

![Ποιο slot χρησιμοποιεί ποιο source](docs/images/sample_slots.png)

Στο repo υπάρχει έτοιμο παράδειγμα: **[`sample/SFLFarmSample.wfs`](sample/SFLFarmSample.wfs)** — απλό σκούρο φόντο, ψηφιακή ώρα/ημερομηνία και ακριβώς **8 θέσεις complication** για τα sources της εφαρμογής
(Wood, Gold, Iron+Crimstone, EUR/USD, FLOWER/USD). Έχει μόνο τα προσωρινά εικονίδια και τη γραμματοσειρά συστήματος — χωρίς γραφικά παιχνιδιού ή εικόνα φόντου.

1. Εγκατάστησε το **Watch Face Studio** και τα δύο APK (κινητό + ρολόι) — τα sources πρέπει να είναι ήδη στο ρολόι.
2. Στο WFS: **File → Open project** → διάλεξε `sample/SFLFarmSample.wfs`. Τα κείμενα όπως `Ready!` είναι μόνο προεπισκόπηση στον editor.
3. Σε κάθε complication layer ο τύπος είναι **Short text** (ή **Small image** για τα εικονίδια) και ο default provider **Empty**· το πραγματικό source επιλέγεται στο ρολόι.
4. Προαιρετικά άλλαξε χρώματα/θέσεις ή εικόνες ([docs/CUSTOM_IMAGES.md](docs/CUSTOM_IMAGES.md)) και κάνε **Save as** για δικό σου αντίγραφο.
5. **Test on watch** ή **Build** και εγκατάσταση του face (π.χ. με Wear Installer 2 / adb).
6. Στο ρολόι: παρατεταμένο πάτημα στο face → **Customize** → πάτα κάθε complication → **SFL Farm Watch** → το source του πίνακα (π.χ. *Farm Wood (trees)* και στις δύο θέσεις Wood).
7. Στο κινητό βάλε API key + farm ID και πάτα **Save + sync now**. Σε λίγα δευτερόλεπτα εμφανίζονται τα πραγματικά δεδομένα.

> Το sample φτιάχτηκε από τη δομή πραγματικού project του WFS αλλά δεν έχει δοκιμαστεί σε όλες τις εκδόσεις. Αν το WFS δώσει σφάλμα, άνοιξε issue με την έκδοσή σου.

## Όριο 8 complications

Το WFS επιτρέπει **το πολύ 8 complication slots ανά face**. Εικονίδιο + κείμενο για 4 πόρους = 8 θέσεις. Λύσεις: χρησιμοποίησε το ζεύγος
**Iron+Crimstone icons/text** (2 θέσεις αντί για 4), βάλε κείμενο + τίτλο σε μία θέση, ή κράτα μόνο κείμενο. Στατικές εικόνες βάλ' τες ως απλά image layers.
Περιλαμβάνεται έτοιμο παράδειγμα (δες παραπάνω) χωρίς προσωπικά στοιχεία ή γραφικά.

## Προβλήματα

* **Μαύρο face μετά την εγκατάσταση**: άλλαξε σε άλλο face και ξανά πίσω.
* **`--` ή `NO KEY`**: βάλε key + farm ID στο κινητό και ξαναδιάλεξε τα sources στο Customize.
* **`KEY? (401/403)`**: λάθος/ληγμένο κλειδί ή η φάρμα δεν πληροί τις απαιτήσεις (VIP/level).
* **`FARM BLOCKED (403/1010)`**: το Cloudflare μπλοκάρει προεπιλεγμένο User-Agent· η εφαρμογή στέλνει δικό της (`sfl-watch-fan-project/1.0`).
* **Το πάτημα δεν κάνει τίποτα**: πρέπει να είναι πραγματική θέση complication· σε Samsung το πρώτο πάτημα μπορεί απλώς να ξυπνήσει την οθόνη. Μέσα σε 60 δλ. ξαναστέλνονται μόνο cached δεδομένα.
* **`↻ phone not reachable`**: έλεγξε το Bluetooth / την εφαρμογή Wear OS του κινητού.

## Άδεια

MIT — δες [LICENSE](LICENSE). Καλύπτει μόνο τον κώδικα και τα προσωρινά εικονίδια, όχι το Sunflower Land.

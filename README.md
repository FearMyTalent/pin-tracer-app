# Pin Tracer

Gratis golf-GPS voor iPhone, Android en Wear OS. Je ziet de afstand tot de green, houdt je score bij en krijgt advies over welke club je pakt. De app is Nederlandstalig, zonder account en zonder reclame.

## Golfbanen

Vijf banen in Noord-Brabant: Best Golf, The Duke, Golfpark De Haverleij, Golfpark De Loonsche Duynen en Golfpark De Bonte Bij.

## Welke toestellen

| Toestel | Nodig | Bijvoorbeeld |
|---|---|---|
| iPhone | iOS 26 of nieuwer | iPhone 11 en nieuwer, iPhone SE vanaf de 2e generatie |
| Android-telefoon | Android 8 of nieuwer | Samsung Galaxy, Google Pixel |
| Horloge | Wear OS 3 of nieuwer, met gps | Samsung Galaxy Watch 4 en nieuwer, Google Pixel Watch |

Er is geen versie voor Apple Watch, iPad of oudere Samsung-horloges met Tizen.

De Android- en Wear OS-versies zijn testversies. Ze worden bij elke bouw automatisch getest op nagebootste toestellen (Android 9 en 16, Wear OS 3, 5 en 6).

## Wat kan de app

**Afstand en kaart**
- Afstand tot voor, midden en achter op de green, elke seconde opnieuw gemeten
- Luchtfoto van elke hole met afstandslijnen, bunkers en water
- Tik op de kaart om te meten hoe ver iets is
- Verplaats de vlag naar waar hij vandaag staat
- Helling van de green, met kleuren, hoogtelijnen en pijlen
- Zonder gps zie je de meters vanaf jouw tee

**Clubadvies**
- Advies uit je eigen tas van maximaal 14 clubs, met de reden erbij als het een andere club is dan op meters
- Caddie: houdt rekening met water, bunkers, out of bounds, smalle fairways en een slag die niet helemaal lukt. Uit te zetten
- Rekent met wind en kou
- Tik op de kaart waar je heen wilt: het advies geldt dan voor dat punt
- Slagen meten: zie hoe ver je sloeg, en na 5 slagen je echte afstand per club

**Score**
- Slagen, strafslagen, chips en putts per hole
- Stableford-punten met je handicap, en advies welke tee bij je past
- Tot vier spelers op één scorekaart, die je als plaatje kunt delen
- 9 of 18 holes, een notitie per hole en al je eerdere rondes
- Eenvoudig scherm met alleen grote cijfers

**Op je horloge**
- Afstand tot voor, midden en achter, met clubadvies en wind
- Luchtfoto van de hele hole met afstandslijnen vanaf jouw plek, bunkers en water. Je kunt inzoomen en schuiven
- Slagen, strafslagen, chips en putts
- Werkt zonder telefoon. Samen met de Android-app deelt het horloge rondes, tas, handicap en vlag. Dat kan alleen als beide apps met dezelfde sleutel zijn ondertekend

Speel je een wedstrijd of een ronde voor je handicap? Zet dan clubs en advies uit bij Info en instellingen (golfregel 4.3a).

## Je gegevens

Je rondes en je locatie blijven op je eigen toestellen. Voor de wind stuurt de app alleen de plek van de golfbaan naar Open-Meteo.

## Downloaden

Pin Tracer staat niet in de App Store of Google Play. Je haalt de nieuwste versie van GitHub; daarvoor moet je zijn ingelogd. Open de bovenste geslaagde bouw, download het bestand onderaan bij Artifacts en pak het zipbestand uit.

| Toestel | Bouw | Bestand |
|---|---|---|
| iPhone | [App bouwen](../../actions/workflows/app.yml?query=is%3Asuccess) | `PinTracer-ipa` |
| Android | [Android bouwen](../../actions/workflows/android.yml?query=is%3Asuccess) | `PinTracer-apk` |
| Horloge | [Horloge bouwen](../../actions/workflows/wear.yml?query=is%3Asuccess) | `PinTracer-horloge-apk` |

Een download voor de iPhone blijft 7 dagen staan, die voor Android en het horloge 30 dagen.

### Op je iPhone zetten

1. Open `PinTracer.ipa` op je computer in Sideloadly en installeer met een apart gratis Apple ID.
2. Alleen de eerste keer, op de iPhone:
   - Instellingen > Algemeen > VPN en apparaatbeheer: vertrouw het Apple ID.
   - Instellingen > Privacy en beveiliging: zet de Ontwikkelaarsmodus aan. De iPhone start opnieuw op.

Met een gratis Apple ID werkt de app 7 dagen. Daarna moet Sideloadly hem verlengen. Je gegevens blijven staan als je een nieuwe versie over de oude heen zet.

### Op je Android-telefoon zetten

Open het APK-bestand op je telefoon en sta toe dat je browser of bestandsbeheer apps installeert.

### Op je horloge zetten

Installeer het APK-bestand vanaf een computer met `adb install`, via draadloze foutopsporing op het horloge.

**Let op bij een nieuwe testversie:** weigert je telefoon of horloge de nieuwe versie, dan moet de oude er eerst af. Je rondes, clubs en handicap op dat toestel ben je dan kwijt.

## Licentie

De code valt onder de [MIT-licentie](LICENSE). Materiaal van anderen houdt zijn eigen licentie; zie de bronnen hieronder.

## Bronnen

Baangegevens: © OpenStreetMap-bijdragers (ODbL). Luchtfoto: PDOK / Beeldmateriaal.nl (CC BY 4.0).
Helling van de greens: Actueel Hoogtebestand Nederland 4, via PDOK (CC0).
Wind: Open-Meteo.com (CC BY 4.0).
Lettertype: Cormorant Garamond ([SIL Open Font License](App/Fonts/OFL.txt)). Tekens op Android: Material Symbols (Apache 2.0).
Lengtes, slagvolgorde en ratings in `data/` komen van de golfbanen zelf.

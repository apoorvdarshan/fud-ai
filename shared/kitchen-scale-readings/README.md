# Kitchen scale readings

How the bytes a Bluetooth kitchen scale sends become grams. Both apps decode them
(`KitchenScaleDecoder.swift` and `KitchenScaleDecoder.kt`), and their tests read
`examples.json`. The apps only subscribe to the weight; no command is sent to a scale.

1. Bytes are hexadecimal, one notification each. Numbers have their high byte first
   unless it says otherwise. Positions count from 0.
2. A weight is in grams, rounded to 0.1 g, whatever unit the scale's display is set to
   (1 oz = 28.349523125 g). Etekcity's fluid ounces are imperial (28.4130625 g of
   water), and its milk is 1.03 g per ml.
3. A wrong checksum, length, fixed byte or unknown unit is no weight, and so is
   anything beyond 15 kg on either side of zero.
4. `stable` is true once the scale says the weight is steady, false while it moves, and
   null when the format doesn't say.
5. `captured` is true when somebody recorded those bytes from a real scale, and false
   when the row was built from the layout below or is broken on purpose.
6. `models` is `[Bluetooth name, format]`. Upper and lower case count as the same, and
   the name only has to start that way. `notYet` are scales the apps know by name but
   can't read.
7. `notABathroomScale` must mean nothing to `ScaleDecoder`, and no bathroom scale's name
   may be in `models` with a format. A kitchen scale never logs a person's weight.
8. `weighings` is what the sheet shows, `at` in seconds. Tare takes off the weight that
   is on the scale at that moment, in the app only. A weight has settled when the scale
   says so, or when it has kept within 0.5 g for 1.5 seconds.

## Formats

| Format | Scales | Listens to | Bytes |
| --- | --- | --- | --- |
| `renpho` | Renpho ES-SNG01 | 1A10 / 1A12 | `55 AA`, `10` steady or `14` moving, `00 04`, grams as a signed 32-bit number, sum of the bytes before |
| `etekcity` | Etekcity ESN00 | 1910 / 2C12 | `FE EF C0 A2 D0 05`, `01` below zero, weight (2), unit, `01` steady, sum from `D0` on. Units: 0 g, 1 lb:oz, 2 ml, 3 fl oz, 4 ml of milk, 5 fl oz of milk, 6 oz. Weight in tenths of g or ml, or hundredths of an ounce |
| `etekcity` | Etekcity ENS-C551S | FFF0 / FFF1 | 16 bytes: `A5 02`, `01 83 A1 00` at 6, `01` below zero at 10, weight at 11 (low byte first), unit at 13, `02` milk at 14, `01` steady at 15. All bytes add up to `FF`. Units: 0 oz, 1 lb:oz, 2 g, 3 ml, 4 fl oz |
| `etekcity` | Etekcity Luminary | FFF0 / FFF1 | 17 bytes: `A5 22`, `01 87 A1 00` at 6, then as above with one more weight byte |
| `arboleaf` | Arboleaf QN-KS | FFF0 / FFF1 | 18 bytes: `10 12`, bit 3 of byte 8 steady, tenths of a gram at 9, sum. Always grams; byte 7 is only the display's unit |
| `lefu` | Futula Kitchen Scale 3, LEFU CK811 | FFF0 / FFF4 | tenths of a gram at 3 (low byte first), `01` below zero at 5. No checksum |
| `futula` | Futula Kitchen Scale 5 | FFF0 / FFF4 | 11 bytes: `CA 00`, whole grams at 3 (low byte first), `01` moving at 9, XOR of the bytes before |
| `accuweight` | AccuWeight CK780BLE | FFF0 / FFF4 | 16 bytes: `CA 00 00 01`, whole grams, then zeros. Sent once the weight is at rest, with the display in grams |
| `bookoo` | Bookoo Themis | 0FFE / FF11 | 20 bytes: `03 0B`, `-` at 6 below zero, hundredths of a gram at 7 (3 bytes), XOR |
| `felicita` | Felicita Arc | FFE0 / FFE1 | `01 02`, then text: `+` or `-`, hundredths of a gram in six digits, ` g` |

## Where they come from, and how sure they are

No scale was at hand. The apps were checked against the bytes in `examples.json` only.

Bytes recorded from a real scale, next to what its display said:

- Renpho ES-SNG01: [Eim-make/renpho-ble](https://github.com/Eim-make/renpho-ble) and
  [lapelotanodobla/ha-renpho-food-scale](https://github.com/lapelotanodobla/ha-renpho-food-scale).
- Etekcity ESN00: [hertzg/metekcity](https://github.com/hertzg/metekcity) (the weight
  bytes in every unit; the frame around them is rebuilt) and
  [SpoolKid #25](https://github.com/marko-p/SpoolKid/issues/25).
- Etekcity ENS-C551S: [metekcity #257](https://github.com/hertzg/metekcity/pull/257),
  [SpoolKid #28](https://github.com/marko-p/SpoolKid/issues/28) and
  [zachdeibert/etekcity-ens-c551s](https://github.com/zachdeibert/etekcity-ens-c551s). Recorded in
  grams only.
- Arboleaf QN-KS: [Jeffpoze/nutrition-journal](https://github.com/Jeffpoze/nutrition-journal), and the
  layout in [dadaloop82/EverShelf](https://github.com/dadaloop82/EverShelf). How it sends a weight
  below zero isn't known.
- Futula Kitchen Scale 5: [SpoolKid #21](https://github.com/marko-p/SpoolKid/issues/21).
- AccuWeight CK780BLE: [SpoolKid #22](https://github.com/marko-p/SpoolKid/issues/22).
- Etekcity Luminary: one source,
  [nickgregorich.com](https://nickgregorich.com/posts/liberating-ble-data), in grams only.

Layout only, with nobody's recording of a weight:

- Futula Kitchen Scale 3 / LEFU CK811:
  [Beanconqueror](https://github.com/graphefruit/Beanconqueror),
  [wdrs/FutulaCoffeeScale](https://github.com/wdrs/FutulaCoffeeScale) and
  [DrSkyFly/Pourista](https://github.com/DrSkyFly/Pourista) agree. They set the scale's unit or clock
  after connecting and the apps here don't, so a scale that waits for that would send no weight.
- Bookoo: the maker's own [protocol document](https://github.com/BooKooCode/OpenSource).
- Felicita: [Beanconqueror](https://github.com/graphefruit/Beanconqueror) and
  [de1app](https://github.com/decentespresso/de1app) agree. Only an empty scale was recorded.

Only the facts about the bytes were taken from these; no code was copied.

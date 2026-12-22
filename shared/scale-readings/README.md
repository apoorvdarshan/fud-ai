# Bluetooth scale readings

How the bytes a bathroom scale sends become a weight. Both apps decode them, and
their tests read `examples.json`. The byte layouts are described at each decoder in
`ScaleDecoder.swift` and `ScaleDecoder.kt`. No scale is written to.

1. Bytes are hexadecimal. `manufacturer` starts with the two-byte company identifier,
   low byte first.
2. A weight is in kg, rounded to the gram, whatever unit the scale sends
   (1 kg = 2.2046226218 lb, 1 st = 6.35029318 kg).
3. Only 10 to 300 kg counts, both ends included. Anything else is no weight, and so
   is a frame with a wrong checksum or length.
4. `stable` is true once the scale has locked its display, false while it settles, and
   null when the format doesn't say.
5. `known` (`advertisements`) is the scale's family when the frame identifies itself, by
   a checksum, a signature, a name or a service, also with nobody standing on it.
6. `bodyMeasurements` are resistances of 200 to 1,500 ohms, both ends included. The
   measurement failed when the scale sends any other value.
7. `connections` are the notifications of one connection, in order. A Renpho scale
   says in one frame which unit its later frames are in.
8. In the Bluetooth standard, a weight of `FFFF` means the weigh-in failed.
9. `at` is the scale's own time stamp, read in the phone's `zone`. A date or time that
   doesn't exist is no time stamp, and the weight still counts.
10. `families` is `[advertised services, name, family]` for scales that are connected
    to.

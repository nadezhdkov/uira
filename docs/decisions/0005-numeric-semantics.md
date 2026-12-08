# 0005: Numbers

Status: proposed. A full conversion and operator table is still to be written.

## Decision
- `Int` 32-bit, `Long`, `Short`, `Byte`, `Float`, `Double`; `Char` is a UTF-16 unit for interop; `Rune` is a Unicode
  scalar value. `Decimal` wraps `BigDecimal`: `+ - *` exact, division needs precision and rounding, scale-insensitive
  equality with matching hash.
- Widening is implicit and lossless; narrowing is a checked conversion that panics or returns a `Result`
  (to be chosen per function name, e.g. `toByteChecked`).
- Arithmetic panics on overflow; `+%`, `-%`, `*%` wrap at every width. Integer division by zero and `MIN / -1`
  panic. Floating point follows IEEE 754: division by zero gives infinity or NaN, with no panic. Overflow and wrapping
  rules apply to integers only.

## TODO
Literal typing (`1` as `Int`, `1L`), mixed `Int`/`Long` arithmetic, floating-point comparison, Java overload
selection with boxed arguments.

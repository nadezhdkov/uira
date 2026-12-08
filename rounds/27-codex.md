**BLOCKING**

- **Java overload resolution breaks existing Int calls.** [Checker.java:1203](/home/hope/Documents/projects/uira-long/prototype/src/uirac/Checker.java:1203) filters applicable overloads using `sameShape`, which now accepts `Int` for `Long`, then requires exactly one candidate. Consequently, `Math.abs(1)` and `Math.max(1, 2)` become ambiguous between their `int` and `long` overloads. Prefer exact matches over widening, with appropriate specificity when multiple widening candidates remain. Calling a sole `long` overload does correctly insert `Ir.Widen`.

**NON-BLOCKING**

- **The verifier does not reserve a Long local’s second slot.** [IrVerifier.java:141](/home/hope/Documents/projects/uira-long/prototype/src/uirac/IrVerifier.java:141) checks only starting-slot keys. An IR containing `Let(Long, slot 0)`, `Let(Int, slot 1)`, then a read of the Long passes these checks despite overwriting half the Long. Match temporary/binding collision checks have the same gap. Check occupied slot intervals, including reverse overlap. The checker’s current allocations appear correct, so this is a verifier protection gap rather than a demonstrated source-program failure.

- **Mixed Int/Long match arms remain rejected.** [Checker.java:1017](/home/hope/Documents/projects/uira-long/prototype/src/uirac/Checker.java:1017) requires identical primitive arm types. A match with `1` and `2L` arms cannot produce Long, even in a Long return context. This is not among the explicitly promised widening contexts, but merits a documented decision and test.

- **Coverage leaves important paths unexercised.** The committed `long_ops` tests cover several arithmetic and slot cases, but should also cover Long-before-reference boundary checks, constructors/super calls, Long-returning matches, discarded Long calls, match/range temporaries after Long locals, and Java overload selection. The corpus [arithmetic case](/home/hope/Documents/projects/uira-long/tests/m1/ok/arithmetic/main.uira:1) is straight-line arithmetic and cannot establish those paths work.

The other requested checks look correct by inspection:

- Parameter/local allocation and `slotOf` account for two slots. Match scrutinees are references; range bounds remain explicitly Int.
- `Do` uses `pop2`, Long returns use `lreturn`, and stack-map frames are library-generated.
- Mixed integer equality widens both operands; the `lcmp` branch directions are correct.
- Negative literal folding admits `Long.MIN_VALUE` while the range check rejects values outside signed 64 bits. Negating a Long expression uses checked subtraction.
- Multiplication’s overflow condition is correct: the signed product fits precisely when its high half equals the sign extension of its low half.
- Long fields and record/enum components are rejected before emission. Remaining one-slot field/component code and missing field widening are therefore unreachable from accepted source; record equality/hash is not a current blocker.

Review was static; I did not run builds or write files.
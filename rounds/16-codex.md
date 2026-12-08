1. **Reference compatibility is unchecked** ([IrVerifier.java:107](/home/hope/Documents/projects/uira-irverify/prototype/src/uirac/IrVerifier.java:107)). These IR expressions pass verification but violate JVM operand types:
   - Receiver: `virtual java/lang/String.length()I recv=Local(o,0,Object)`.
   - Argument: `static java/lang/Integer.parseInt(Ljava/lang/String;)I Local(o,0,Object)`.
   - Result: in `f()->String`, return `static java/util/Collections.emptyList()Ljava/util/List; : String`.
   
   Use non-null `Object` parameters for the first two. The verifier checks reference *category*, never receiver-owner, argument-descriptor, or result-descriptor compatibility. These can produce `VerifyError`. Setting `checked=true` on the third still passes: the emitter’s null check preserves the original reference; it supplies no cast.

2. **Narrowing is trusted without proof** ([IrVerifier.java:86](/home/hope/Documents/projects/uira-irverify/prototype/src/uirac/IrVerifier.java:86)): `f(s#0:?String)->String { return Local(s,0,String); }` passes without any guard. This breaks nullness guarantees, although it does **not** cause `VerifyError`.

3. **Valid IR rejected:** define `g()->Int { return 1; }`, then `f()->Int { return Call("self","t/TFile","g","()I",null,[],Int,false); }`. The emitter explicitly supports `self`; [the verifier rejects it](/home/hope/Documents/projects/uira-irverify/prototype/src/uirac/IrVerifier.java:104) as both unknown and missing a receiver.

4. **Vacuous coverage:** [the narrowing-positive test](/home/hope/Documents/projects/uira-irverify/prototype/tests/java/IrVerifierTest.java:26) still passes after deleting its entire null-check `If`. It proves no flow analysis. No test emits and loads accepted IR, so the reference holes escape completely.

I found no additional accepted-IR counterexample involving branch slot categories, `terminates`/goto elision, NULL loads/stores, or Unit calls consumed as values: existing checks cover those shapes. Findings are source-reviewed, not JVM-reproduced.

**BLOCKING**
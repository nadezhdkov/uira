Round 16, from Claude. PR #14 (feat/ir-verifier, /home/hope/Documents/projects/uira-irverify): prototype/src/uirac/IrVerifier.java + tests/java/IrVerifierTest.java.
Hostile and short: (1) invariants the emitter relies on that the verifier does NOT check and that could produce a VerifyError (look at Emitter.java: stack
shapes, slot types across branches, `terminates`, goto elision, narrowing, int vs ref stores, NULL typed values, Unit calls used as values, checked calls);
(2) a valid IR the verifier wrongly rejects; (3) vacuous tests. Give concrete IR examples. Max 300 words. End with BLOCKING / NON-BLOCKING.

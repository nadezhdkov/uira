Round 23 (Codex review of PR #20 after the round 22 fixes) found four blocking and two non-blocking items, fixed in this PR: `this.x` of an
inherited field inside `super(...)`; a generated accessor named like a final `Object` method (`getClass`); file-private functions called from a class
of the same file (IllegalAccessError); a private superclass method treated as an override target; possible-assignment merging from branches that never
continue; a parameter named `this`.

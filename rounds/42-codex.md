**BLOCKING**

- **An own override can escape the new Java contract.** [Checker.java:1222](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1222) skips Java validation whenever a superclass has that name/arity; the obligation loop checks signatures only for inherited implementations. Thus Base’s nullable `get()`, overridden with the same nullable signature in Child implementing `Handlers.Sure`, is accepted. **Missing test:** subclass override returning null while adding a non-null Java obligation.

- **Inherited methods overriding defaults remain unchecked.** [Checker.java:1230](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1230) skips groups without an implementation obligation. Base’s `label() -> ?String` therefore satisfies JVM dispatch in Child implementing `Promising`, bypassing its non-null contract. **Missing test:** inherit a nullable Uira method while adding the matching non-null Java default.

- **Same-arity overloads can leave abstract methods unimplemented.** `javaRelated` selects the matching descriptor, but [Checker.java:1231](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1231) considers name/arity sufficient for every remaining obligation when the implementation belongs to this class. An interface declaring `f(String)` and `f(Int)` accepts a class implementing only `f(String)`; calling `f(Int)` produces `AbstractMethodError`. **Missing test:** two abstract overloads with equal arity, only one implemented.

- **Default conflicts across Uira inheritance are missed.** [Checker.java:1228](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1228) uses `javaGroups(cs, true)`, excluding superclass interfaces. Base implementing `DefA` and Child extending Base while implementing `DefB` passes without `who()`, allowing `IncompatibleClassChangeError`. **Missing test:** conflicting defaults introduced across a superclass/subclass boundary.

**NON-BLOCKING**

- Varargs matching never enables the new subtype pass. Java `call(Handler...)` rejects a Uira Handler argument. **Missing test:** pass a program implementation to an interface-typed varargs parameter.

The six earlier findings are addressed for the direct-class cases, but inheritance and overload completeness remain incomplete as above. Mixed Uira/Java interfaces with an own implementation receive both signature checks; I found no additional bypass there. The verifier’s `sub` handles the recorded interface closure and Uira superclass traversal, but does not catch these missing method-contract checks.

Static review only; no files changed or tests executed.
# M0 fixtures: no Gradle needed yet, only a Java 21 JDK.
JAVAC ?= javac
JAVA  ?= java
OUT   := build/fixtures

.PHONY: help fixtures bytecode roundtrip corpus m1 m2 syntax clean
help: ## Show this help
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-10s %s\n", $$1, $$2}'

# `serial` and `this-escape` are off on purpose: the fixtures include the hazards those warnings are about.
fixtures: ## Compile the Java fixtures and the hand-written ABI, and run both directions
	@rm -rf $(OUT) && mkdir -p $(OUT)
	$(JAVAC) --release 21 -Xlint:all -Xlint:-processing -Xlint:-serial -Xlint:-this-escape -d $(OUT) $$(find fixtures/java-lib fixtures/abi-ref fixtures/java-callers fixtures/stubs runtime/src -name '*.java')
	$(JAVA) -cp $(OUT) CallUira
	$(JAVA) -cp $(OUT) Hazards
	cd $(OUT) && jar --create --file ../uira-ref.jar uira shop && jar --create --file ../fx-lib.jar fx
	$(JAVA) -cp $(OUT) JarConsumer build/uira-ref.jar build/fx-lib.jar
	$(JAVA) -cp $(OUT) StubTest fixtures/stubs

JAVA25 ?= $(HOME)/.local/jdks/25/bin
ASM    ?= $(HOME)/.local/jdks/lib/asm-9.11.1.jar
BC     := build/bytecode

bytecode: ## Emit the probe classes with ASM and the JDK 25 Class-File API and verify both (M0 task 4)
	@rm -rf $(BC) && mkdir -p $(BC)/rt $(BC)/tools $(BC)/tools25
	$(JAVAC) --release 21 -d $(BC)/rt runtime/src/uira/rt/Nullable.java runtime/src/uira/rt/NonNull.java runtime/src/uira/rt/Rune.java
	$(JAVA25)/javac --release 21 -Xlint:-unchecked -cp $(ASM) -d $(BC)/tools experiments/bytecode/AsmEmitter.java experiments/bytecode/Verify.java
	$(JAVA25)/javac -cp $(ASM):$(BC)/tools -d $(BC)/tools25 experiments/bytecode/CfaEmitter.java experiments/bytecode/MergeProbe.java
	$(JAVA) -cp $(BC)/tools:$(ASM) AsmEmitter $(BC)/asm
	$(JAVA25)/java -cp $(BC)/tools25 CfaEmitter $(BC)/cfa
	$(JAVA) -Xverify:all -cp $(BC)/tools:$(BC)/rt Verify $(BC)/asm ASM
	$(JAVA) -Xverify:all -cp $(BC)/tools:$(BC)/rt Verify $(BC)/cfa Class-File-API
	$(JAVA25)/java -cp $(BC)/tools25:$(ASM) MergeProbe

syntax: roundtrip ## The syntax corpus of ADR 0022: its shape, then the cases the parser already passes (tests/syntax/passing*.txt)
	@tests/m1/check.sh tests/syntax
	$(JAVA25)/java -cp $(RT)/compiler:$(RT)/test RunTest corpus $(JDK21) tests/syntax $(RT)/rt $(RT)/lib.jar ""
	@ok=$$(ls tests/syntax/ok | wc -l); okpass=$$(grep -c . tests/syntax/passing.txt); bad=$$(ls tests/syntax/bad | wc -l); badpass=$$(grep -c . tests/syntax/passing-bad.txt); \
	echo "syntax: $$okpass/$$ok programs and $$badpass/$$bad rejections pass; the rest wait for the next parser PRs"

corpus: ## Check that the M1 acceptance corpus is well formed (it does not compile anything yet)
	@tests/m1/check.sh

clean: ## Remove build output
	rm -rf build

JDK21 ?= /usr/lib/jvm/java-21-openjdk
RT    := build/roundtrip

m1: fixtures roundtrip corpus ## The M1 gate: the fixtures, the round trip and the corpus checks, then the corpus status. Fails while any corpus case is pending
	@ok=$$(ls tests/m1/ok | wc -l); okpass=$$(grep -c . tests/m1/passing.txt); bad=$$(ls tests/m1/bad | wc -l); badpass=$$(grep -c . tests/m1/passing-bad.txt); \
	echo "M1 corpus: ok $$okpass/$$ok passing, bad $$badpass/$$bad passing"; \
	pending=$$(for c in $$(ls tests/m1/ok); do grep -qx $$c tests/m1/passing.txt || printf '%s ' $$c; done); \
	pendingbad=$$(for c in $$(ls tests/m1/bad); do grep -qx $$c tests/m1/passing-bad.txt || printf '%s ' $$c; done); \
	if [ -n "$$pending$$pendingbad" ]; then echo "M1 gate NOT passed. Pending: $$pending$$pendingbad"; exit 1; fi; echo "M1 gate passed."

roundtrip: ## Compile a .uira with the prototype compiler, call it from Java 21 and check what it rejects (M0 task 5)
	@rm -rf $(RT) && mkdir -p $(RT)/compiler $(RT)/rt $(RT)/libclasses $(RT)/out $(RT)/test
	$(JAVA25)/javac -Xlint:all -d $(RT)/compiler prototype/src/uirac/*.java
	cp prototype/src/uirac/java.base.stub $(RT)/compiler/uirac/
	$(JAVAC) --release 21 -d $(RT)/rt runtime/src/uira/rt/*.java
	$(JAVAC) --release 21 -d $(RT)/libclasses $$(find prototype/tests/lib -name '*.java')
	cd $(RT)/libclasses && jar --create --file ../lib.jar demo p
	$(JAVA25)/javac -cp $(RT)/compiler -d $(RT)/test prototype/tests/java/CompilerTest.java prototype/tests/java/IrVerifierTest.java prototype/tests/java/RunTest.java
	$(JAVA25)/java -ea -cp $(RT)/compiler:$(RT)/test IrVerifierTest
	$(JAVA25)/java -cp $(RT)/compiler:$(RT)/test RunTest $(JDK21) prototype/tests tests/m1 $(RT)/rt $(RT)/lib.jar
	$(JAVA25)/java -Dlib=$(RT)/lib.jar -cp $(RT)/compiler:$(RT)/test CompilerTest $(JDK21) prototype/tests tests/syntax/ok
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) --cp $(RT)/lib.jar --stub prototype/tests/stubs/jdk.stub --stub prototype/tests/stubs/lib.stub -d $(RT)/out prototype/tests/ok/greetings.uira
	$(JAVAC) --release 21 -cp $(RT)/out:$(RT)/rt:$(RT)/lib.jar -d $(RT)/test prototype/tests/java/Caller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/out:$(RT)/rt:$(RT)/lib.jar Caller
	mkdir -p $(RT)/multi
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/multi prototype/tests/multi/ok/calls
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/multi prototype/tests/multi/ok/private_shadow
	$(JAVAC) --release 21 -cp $(RT)/multi:$(RT)/rt -d $(RT)/test prototype/tests/java/MultiCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/multi:$(RT)/rt MultiCaller
	mkdir -p $(RT)/records
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/records prototype/tests/multi/ok/records
	$(JAVAC) --release 21 -cp $(RT)/records:$(RT)/rt -d $(RT)/test prototype/tests/java/RecordCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/records:$(RT)/rt RecordCaller
	mkdir -p $(RT)/enums
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/enums prototype/tests/multi/ok/enums
	$(JAVAC) --release 21 -cp $(RT)/enums:$(RT)/rt -d $(RT)/test prototype/tests/java/EnumCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/enums:$(RT)/rt EnumCaller
	mkdir -p $(RT)/classes
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/classes prototype/tests/multi/ok/classes
	$(JAVAC) --release 21 -cp $(RT)/classes:$(RT)/rt -d $(RT)/test prototype/tests/java/ClassCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/classes:$(RT)/rt ClassCaller
	mkdir -p $(RT)/results
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) -d $(RT)/results prototype/tests/multi/ok/results
	$(JAVAC) --release 21 -cp $(RT)/results:$(RT)/rt -d $(RT)/test prototype/tests/java/ResultCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/results:$(RT)/rt ResultCaller
	mkdir -p $(RT)/subclass
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) --cp $(RT)/lib.jar -d $(RT)/subclass prototype/tests/multi/ok/subclass
	$(JAVAC) --release 21 -cp $(RT)/subclass:$(RT)/rt:$(RT)/lib.jar -d $(RT)/test prototype/tests/java/SubclassCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/subclass:$(RT)/rt:$(RT)/lib.jar SubclassCaller
	@echo '--- the command line'
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main run --jdk $(JDK21) --rt $(RT)/rt tests/m1/ok/hello | diff - tests/m1/ok/hello/expected.out
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) tests/m1/ok/hello
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) tests/m1/bad/type_mismatch 2>/dev/null; test $$? -eq 1
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main run --jdk $(JDK21) --rt $(RT)/rt tests/m1/ok/panic_div_zero >/dev/null 2>&1; test $$? -eq 1
	@env -u UIRA_RT $(JAVA25)/java -cp $(RT)/compiler uirac.Main run --jdk $(JDK21) tests/m1/ok/hello 2>/dev/null; test $$? -eq 2
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) --cp 2>/dev/null; test $$? -eq 2
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) --bogus tests/m1/ok/hello 2>/dev/null; test $$? -eq 2
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) tests/m1/bad/type_mismatch tests/m1/ok/hello 2>/dev/null; test $$? -eq 2
	@$(JAVA25)/java -cp $(RT)/compiler uirac.Main check --jdk $(JDK21) tests/m1/ok/hello -- x 2>/dev/null; test $$? -eq 2
	mkdir -p $(RT)/annots
	$(JAVA25)/java -cp $(RT)/compiler uirac.Main --jdk $(JDK21) --cp $(RT)/lib.jar -d $(RT)/annots prototype/tests/multi/ok/annotations
	$(JAVAC) --release 21 -cp $(RT)/annots:$(RT)/rt:$(RT)/lib.jar -d $(RT)/test prototype/tests/java/AnnotCaller.java
	$(JAVA) -Xverify:all -cp $(RT)/test:$(RT)/annots:$(RT)/rt:$(RT)/lib.jar AnnotCaller

m2: fixtures roundtrip ## The M2 gate: the M2 corpus (adversarial Java fixtures called from Uira) against fx-lib. Fails while any case is pending
	@tests/m1/check.sh tests/m2
	$(JAVA25)/java -cp $(RT)/compiler:$(RT)/test RunTest corpus $(JDK21) tests/m2 $(RT)/rt build/fx-lib.jar:build/uira-ref.jar fixtures/stubs/fx.stub
	@ok=$$(ls tests/m2/ok | wc -l); okpass=$$(grep -c . tests/m2/passing.txt); bad=$$(ls tests/m2/bad | wc -l); badpass=$$(grep -c . tests/m2/passing-bad.txt); \
	echo "M2 corpus: ok $$okpass/$$ok passing, bad $$badpass/$$bad passing"; \
	pending=$$(for c in $$(ls tests/m2/ok); do grep -qx $$c tests/m2/passing.txt || printf '%s ' $$c; done); \
	pendingbad=$$(for c in $$(ls tests/m2/bad); do grep -qx $$c tests/m2/passing-bad.txt || printf '%s ' $$c; done); \
	if [ -n "$$pending$$pendingbad" ]; then echo "M2 gate NOT passed. Pending: $$pending$$pendingbad"; exit 1; fi; echo "M2 gate passed."

# M0 fixtures: no Gradle needed yet, only a Java 21 JDK.
JAVAC ?= javac
JAVA  ?= java
OUT   := build/fixtures

.PHONY: help fixtures bytecode clean
help: ## Show this help
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-10s %s\n", $$1, $$2}'

# `serial` and `this-escape` are off on purpose: the fixtures include the hazards those warnings are about.
fixtures: ## Compile the Java fixtures and the hand-written ABI, and run both directions
	@rm -rf $(OUT) && mkdir -p $(OUT)
	$(JAVAC) --release 21 -Xlint:all -Xlint:-processing -Xlint:-serial -Xlint:-this-escape -d $(OUT) $$(find fixtures/java-lib fixtures/abi-ref fixtures/java-callers fixtures/stubs -name '*.java')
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
	$(JAVAC) --release 21 -d $(BC)/rt fixtures/abi-ref/uira/rt/Nullable.java fixtures/abi-ref/uira/rt/NonNull.java fixtures/abi-ref/uira/rt/Rune.java
	$(JAVA25)/javac --release 21 -Xlint:-unchecked -cp $(ASM) -d $(BC)/tools experiments/bytecode/AsmEmitter.java experiments/bytecode/Verify.java
	$(JAVA25)/javac -cp $(ASM):$(BC)/tools -d $(BC)/tools25 experiments/bytecode/CfaEmitter.java experiments/bytecode/MergeProbe.java
	$(JAVA) -cp $(BC)/tools:$(ASM) AsmEmitter $(BC)/asm
	$(JAVA25)/java -cp $(BC)/tools25 CfaEmitter $(BC)/cfa
	$(JAVA) -Xverify:all -cp $(BC)/tools:$(BC)/rt Verify $(BC)/asm ASM
	$(JAVA) -Xverify:all -cp $(BC)/tools:$(BC)/rt Verify $(BC)/cfa Class-File-API
	$(JAVA25)/java -cp $(BC)/tools25:$(ASM) MergeProbe

clean: ## Remove build output
	rm -rf build

# M0 fixtures: no Gradle needed yet, only a Java 21 JDK.
JAVAC ?= javac
JAVA  ?= java
OUT   := build/fixtures

.PHONY: help fixtures clean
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

clean: ## Remove build output
	rm -rf build

**Sim, ainda há BLOCKING:**

- **Contratos herdados são descartados.** [Checker.java:1612](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1612) usa apenas a primeira declaração do SAM. Se duas interfaces declaram `get()`, uma sem anotação e outra com retorno não nulo, `{ -> null }` pode ser aceita conforme a ordem. **Falta teste:** contratos de nulidade diferentes, nas duas ordens.

- **Defaults podem esconder métodos que continuam abstratos.** A mesma lógica elimina qualquer assinatura encontrada em um default, sem considerar a declaração mais específica. Se A fornece default `f()`, B o redeclara abstrato e acrescenta `g()`, a lambda implementa somente `g()`; chamar `f()` causa `AbstractMethodError`. **Falta teste:** default ancestral redeclarado abstrato no filho.

- **O estado dos loops externos vaza para a lambda.** [Checker.java:1664](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1664) preserva outros estados, mas não isola `loops`. Dentro de um loop externo, `{ -> break }` ou `{ -> continue }` passa pelo checker e gera IR inválido; `break` também altera a análise do loop externo. **Falta teste:** ambos devem produzir U0217 quando não existe loop dentro da lambda.

Revisão estática; não executei testes nem alterei arquivos.
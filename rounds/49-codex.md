**Ainda há um BLOCKING:** `lambdaTo` não verifica se a interface Java é pública/acessível. Um método Java público pode receber uma interface não pública; a lambda é aceita, mas a classe gerada em outro pacote falha com `IllegalAccessError`. [Checker.java:1600](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1600)

**Falta teste:** método público recebendo um SAM não público, chamado por lambda de outro pacote.

Os três bloqueios da rodada 48 estão corrigidos no código inspecionado. Revisão estática, sem executar testes ou alterar arquivos.
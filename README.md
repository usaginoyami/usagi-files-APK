# Usagi Files 🐰

Gerenciador de arquivos da suíte UsagiNoYami. Kotlin + Jetpack Compose, tema vermelho e preto.
Android 11+ (API 30), uso pessoal.

## Recursos
- Navegar, copiar, mover, renomear, criar pasta, compartilhar
- **Progresso e CANCELAR** ao copiar, mover, compactar e converter (cópia cancelada não deixa lixo). A data de modificação é preservada ao copiar
- Apagar vai para a **lixeira própria** (`.UsagiTrash`), com restaurar e esvaziar. Itens antigos saem sozinhos (7, 30, 90 dias ou nunca)
- **Busca** por nome na pasta atual e subpastas, com **filtros** de tipo, tamanho mínimo e data
- **Duplicados**: compara o conteúdo (tamanho → hash parcial → SHA-256), mantém o mais antigo e manda as cópias para a lixeira. Dá pra limitar a uma pasta e ignorar arquivos pequenos
- **Analisar espaço**: tamanho de cada pasta (com drill-down) e os 50 maiores arquivos, com atalho para a lixeira
- **Recentes**: o que foi mexido nas últimas 24 h, 3, 7 ou 30 dias
- **Detalhes** de arquivos e pastas (tamanho real, conteúdo, dimensões de imagem)
- **ZIP**: compactar a seleção e extrair `.zip` (recusa caminhos suspeitos)
- **Converter imagens** (PNG / JPG / WEBP, com qualidade). O original fica intacto, a rotação das fotos é respeitada e a data/GPS da câmera vão para o JPG
- Espaço livre, **favoritos** (☆ na pasta atual) e atalhos (Download, DCIM, WhatsApp…)
- Lista ou grade com miniaturas, ordem crescente/decrescente, seleção múltipla (toque longo)
- Temas: vermelho (padrão), violeta e ciano. Tema, ordem, grade, ocultos, favoritos e prazo da lixeira ficam salvos

## Como abrir
1. Android Studio → **Open** → pasta `usagi-files`
2. Aguarde o Gradle sincronizar
3. Rode no celular. Na primeira vez o app pede **"Acesso a todos os arquivos"** (Configurações do Android)

## Estrutura
- `core-theme/` — mesmo módulo de tema do Usagi Calc (cópia). Quando a suíte tiver mais apps, vale mover para um repo próprio (ex.: `usagi-suite-theme`) e usar como submódulo
- Kotlin puro (testável na JVM, sem Android): `FileOps.kt` (arquivos, lixeira `Trash`, busca, progresso), `DuplicateFinder.kt`, `ZipOps.kt`, `SpaceAnalyzer.kt`
- `ImageConverter.kt` — conversão de imagens (Android, EXIF)
- `Prefs.kt` — preferências salvas
- `FilesViewModel.kt` — estado e ações
- `FilesScreen.kt`, `ExtraScreens.kt`, `SpaceScreens.kt` — telas (navegador, lixeira, duplicados, espaço, recentes, permissão)
- `app/src/test/` — testes (`./gradlew test`)

## Observações
- A permissão de acesso total é restrita pela Play Store. Para uso pessoal (APK em Releases) funciona normalmente
- A lixeira fica no armazenamento interno; apagar um arquivo de um cartão SD copia para a lixeira (mais lento)

## Próximos passos
- [ ] Olhos do mascote acendendo ao concluir uma operação
- [ ] PNG do mascote com fundo transparente
- [ ] Publicar em `usaginoyami/usagi-files` (Releases com APK)
- [ ] Extrair ZIP com senha / RAR / 7z
- [ ] Voltar para a última pasta aberta ao reabrir o app

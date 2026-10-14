# Usagi Files 🐰

Gerenciador de arquivos da suíte UsagiNoYami. Kotlin + Jetpack Compose, tema vermelho e preto.
Android 11+ (API 30), uso pessoal.

## Recursos
- Navegar, copiar, mover, renomear, criar pasta
- Apagar vai para a **lixeira própria** (`.UsagiTrash`), com restaurar e esvaziar
- **Busca** por nome na pasta atual e subpastas
- **Duplicados**: compara o conteúdo (tamanho → hash parcial → SHA-256), mantém o mais antigo e manda as cópias para a lixeira
- **Converter imagens** (PNG / JPG / WEBP, com qualidade), o original fica intacto
- Lista ou grade com miniaturas de imagens e vídeos
- Seleção múltipla (toque longo)
- Temas: vermelho (padrão), violeta e ciano

## Como abrir
1. Android Studio → **Open** → pasta `usagi-files`
2. Aguarde o Gradle sincronizar
3. Rode no celular. Na primeira vez o app pede **"Acesso a todos os arquivos"** (Configurações do Android)

## Estrutura
- `core-theme/` — mesmo módulo de tema do Usagi Calc (cópia). Quando a suíte tiver mais apps, vale mover para um repo próprio (ex.: `usagi-suite-theme`) e usar como submódulo
- `app/.../FileOps.kt` — operações de arquivo, lixeira (`Trash`), tipos; Kotlin puro, testável na JVM
- `app/.../DuplicateFinder.kt` — detector de duplicados
- `app/.../ImageConverter.kt` — conversão de imagens (Android)
- `app/.../FilesViewModel.kt` — estado e ações
- `app/.../FilesScreen.kt`, `ExtraScreens.kt` — telas (navegador, lixeira, duplicados, permissão)
- `app/src/test/` — testes

## Observações
- A permissão de acesso total é restrita pela Play Store. Para uso pessoal (APK em Releases) funciona normalmente
- A lixeira fica no armazenamento interno; apagar um arquivo de um cartão SD copia para a lixeira (mais lento)

## Próximos passos
- [ ] Mostrar quanto espaço está livre no armazenamento
- [ ] Compactar / extrair ZIP
- [ ] Favoritos e atalhos (Download, DCIM, WhatsApp)
- [ ] Olhos do mascote acendendo ao concluir uma operação
- [ ] Preservar a data de modificação ao copiar
- [ ] Salvar tema, ordem e modo lista/grade
- [ ] PNG do mascote com fundo transparente
- [ ] Publicar em `usaginoyami/usagi-files` (Releases com APK)

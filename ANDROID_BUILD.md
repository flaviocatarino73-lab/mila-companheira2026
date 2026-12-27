# Mila AI Android

Project Android nativo em Kotlin/Jetpack Compose. O código-fonte Android deve ficar em `android/MilaAI/`.

## Compilação automática

O workflow `.github/workflows/android-build.yml` compila a variante debug em cada alteração aos ficheiros Android e permite execução manual em **Actions → Mila AI Android APK → Run workflow**.

O APK é publicado como artefacto da execução, com retenção de 14 dias.

## Estado actual

O repositório contém actualmente o protótipo PWA na raiz. O projecto Android ainda precisa de ser importado para `android/MilaAI/` antes de o workflow poder produzir um APK. A criação do workflow, por si só, não significa que exista um APK compilado.

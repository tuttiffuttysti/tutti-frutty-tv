# Tutti Frutty TV

App para las TCL (Google TV) que reproduce en bucle videos y fotos subidos a Supabase.
Las TVs revisan cambios cada 5 min y guardan todo localmente (funcionan sin internet).

## 1. Supabase (10 min)
1. Crea un proyecto nuevo en supabase.com.
2. SQL Editor → pega `supabase/setup.sql` → Run.
3. Authentication → Users → **Add user** (tu correo + contraseña).
4. Authentication → Sign In / Providers → **desactiva "Allow new users to sign up"** (importante: si no, cualquiera podría crear cuenta y controlar las TVs).
5. Settings → API: copia **Project URL** y **anon public key**.

## 2. Panel (5 min)
1. En `panel/index.html` pega la URL y la anon key arriba.
2. Arrastra la carpeta `panel` a app.netlify.com/drop.
3. Entra con tu usuario, elige la pestaña de la pantalla y sube los videos/fotos.
   Cada archivo se puede mover a Pantalla 1, 2 o Ambas.

## 3. Compilar el APK con GitHub (10 min)
1. Crea un repo nuevo en GitHub y sube TODO el contenido de esta carpeta
   (incluida la carpeta oculta `.github`; usa GitHub Desktop si la web no la sube).
2. Repo → Settings → Secrets and variables → Actions → New secret:
   - `SUPABASE_URL`
   - `SUPABASE_ANON_KEY`
3. Actions → "Compilar APK" → Run workflow.
4. Al terminar (~5 min) el APK queda en **Releases** → `TuttiFruttyTV.apk`.

## 4. Instalar en cada TCL
1. Ajustes → Sistema → Acerca de → pulsa 7 veces "Compilación del SO" (modo desarrollador).
2. Instala la app **Downloader** desde Google Play.
3. Ajustes → Privacidad/Seguridad → Fuentes desconocidas → permitir a Downloader.
4. En Downloader escribe el enlace del APK (si el repo es público:
   `https://github.com/TU_USUARIO/TU_REPO/releases/latest/download/TuttiFruttyTV.apk`).
   Si el repo es privado: pasa el APK por USB y ábrelo con un explorador de archivos.
5. Al abrirla la primera vez, elige "Pantalla 1 (izquierda)" o "Pantalla 2 (derecha)".
   Para cambiarla después: mantén presionado OK en el control.
6. "Tutti Frutty TV" aparece junto a "Tutty TV"; el cliente elige cuál abrir.

## Actualizar la app
Cualquier cambio subido a `main` genera un APK nuevo. Se instala encima sin desinstalar
(siempre se firma con `app/tutti.keystore`; no la borres).

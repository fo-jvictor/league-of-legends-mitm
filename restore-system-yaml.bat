@echo off
REM Restaura o system.yaml original a partir do system.yaml.backup, sem subir proxies,
REM sem abrir a GUI e sem matar/relancar o cliente. Use isto se o app foi morto a forca
REM (taskkill / crash / reinicio) antes do shutdown hook e o LoL parou de conectar.
setlocal

REM 1) Localiza o Java: JAVA_HOME, depois o Liberica 21 desta maquina, depois o PATH.
set "JAVA_BIN=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_BIN=%JAVA_HOME%\bin\java.exe"
if "%JAVA_BIN%"=="java" if exist "%USERPROFILE%\.jdks\liberica-21.0.4\bin\java.exe" set "JAVA_BIN=%USERPROFILE%\.jdks\liberica-21.0.4\bin\java.exe"

REM 2) Localiza as classes compiladas (Maven: target\classes; IntelliJ: out\production\...).
set "ROOT=%~dp0"
set "CLASSES="
if exist "%ROOT%target\classes" set "CLASSES=%ROOT%target\classes"
if not defined CLASSES if exist "%ROOT%out\production\league-of-legends-mitm" set "CLASSES=%ROOT%out\production\league-of-legends-mitm"
if not defined CLASSES (
  echo [restore] Classes compiladas nao encontradas.
  echo [restore] Compile o projeto primeiro ^(mvn compile, ou Build no IntelliJ^) e rode de novo.
  exit /b 1
)

REM 3) Dependencias (baixadas pelo Maven em ~/.m2).
set "M2=%USERPROFILE%\.m2\repository"
set "CP=%CLASSES%;%M2%\org\yaml\snakeyaml\2.2\snakeyaml-2.2.jar;%M2%\org\json\json\20240303\json-20240303.jar"

echo [restore] Java: %JAVA_BIN%
"%JAVA_BIN%" -cp "%CP%" org.example.Main --restore
set "RC=%ERRORLEVEL%"
endlocal & exit /b %RC%

@echo off
setlocal EnableExtensions EnableDelayedExpansion
REM Windows cmd helper. Git Bash: bash run-local.sh
REM   run-local.bat up ^| run ^| start ^| init ^| migrate ^| smoke ^| test ^| stop ^| wipe ^| status ^| logs

set "SCRIPT_DIR=%~dp0"
if "%SCRIPT_DIR:~-1%"=="\" set "SCRIPT_DIR=%SCRIPT_DIR:~0,-1%"
set "REPO_ROOT=%SCRIPT_DIR%\.."
set "COMPOSE_DIR=%SCRIPT_DIR%\deps"
set "JAR=%REPO_ROOT%\keycloak-providers\target\mosip-keycloak-providers.jar"
set "MIGRATE_JSON=%SCRIPT_DIR%\.local\export\mosip-realm.json"
set "BASE=http://127.0.0.1:8180/auth"
set "READY=%BASE%/realms/master"

set "CMD=%~1"
if "%CMD%"=="" goto :help
if /I "%CMD%"=="help" goto :help
if /I "%CMD%"=="-h" goto :help
if /I "%CMD%"=="up" goto :up
if /I "%CMD%"=="rebuild" goto :rebuild
if /I "%CMD%"=="run" goto :run
if /I "%CMD%"=="start" goto :start
if /I "%CMD%"=="init" goto :init
if /I "%CMD%"=="migrate" goto :migrate
if /I "%CMD%"=="migrate-import" goto :migrate_import
if /I "%CMD%"=="migrate-repair" goto :migrate_repair
if /I "%CMD%"=="migrate-verify" goto :migrate_verify
if /I "%CMD%"=="smoke" goto :smoke
if /I "%CMD%"=="test" goto :test
if /I "%CMD%"=="apitest" goto :test
if /I "%CMD%"=="stop" goto :stop
if /I "%CMD%"=="wipe" goto :wipe
if /I "%CMD%"=="status" goto :status
if /I "%CMD%"=="logs" goto :logs
echo unknown command '%CMD%'
goto :help

:help
echo %~nx0 [command]
echo   up        Start Postgres only (:5456^)
echo   rebuild   mvn package keycloak-providers
echo   run       rebuild + start Keycloak
echo   start     Start Keycloak with the existing jar
echo   init      Provision an empty mosip realm ^(not imported 16 data^)
echo   migrate   Wipe, start 26, import .local\export\mosip-realm.json, repair, verify
echo   migrate-import  Import mosip JSON only ^(Keycloak already running^)
echo   migrate-repair  26 user-profile / session_state / basic / PMS action
echo   migrate-verify  Count users/clients and print local URLs
echo   smoke     GET /auth/realms/master
echo   test      API checks ^(themes, discovery, token, providers^)
echo   stop      Stop containers, keep data
echo   wipe      compose down -v ^(deletes the local realm database^)
echo   status    docker compose ps
echo   logs      follow logs
call :show_urls
exit /b 0

:up
pushd "%COMPOSE_DIR%"
docker compose up -d postgres
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

:rebuild
pushd "%REPO_ROOT%"
call mvn -B -f keycloak-providers\pom.xml -DskipTests package
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

:start
if not exist "%JAR%" (
  echo ERROR: missing %JAR%
  echo Run: %~nx0 rebuild
  exit /b 1
)
pushd "%COMPOSE_DIR%"
docker compose up -d postgres keycloak
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" exit /b %RC%
call :wait_ready
if errorlevel 1 exit /b 1
call :show_urls
exit /b 0

:run
call :rebuild
if errorlevel 1 exit /b 1
call :start
exit /b %ERRORLEVEL%

:wait_ready
echo Waiting for %READY%
set /a N=0
:wait_loop
set /a N+=1
if !N! GEQ 90 (
  echo ERROR: Keycloak did not become ready. Check: %~nx0 logs
  exit /b 1
)
powershell -NoProfile -Command "try { $r = Invoke-WebRequest -UseBasicParsing '%READY%'; if ($r.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }"
if not errorlevel 1 (
  echo Keycloak is up
  exit /b 0
)
powershell -NoProfile -Command "Start-Sleep -Seconds 4"
goto :wait_loop

:init
call :wait_ready
if errorlevel 1 exit /b 1
echo Creating the mosip realm ^(captcha keys are local placeholders^)
docker run --rm --network keycloak-local_default ^
  -v "%REPO_ROOT%\keycloak-init\keycloak_init.py:/opt/init/keycloak_init.py:ro" ^
  -v "%SCRIPT_DIR%\input.yaml:/opt/init/input.yaml:ro" ^
  python:3.11-slim ^
  sh -c "pip install -q python-keycloak==0.26.1 PyYAML==6.0.1 && env ctk-captcha-site-key=local-site-key ctk-captcha-secret-key=local-secret ctk-captcha-use-recaptcha-net=false python /opt/init/keycloak_init.py http://keycloak:8080/auth/ admin admin /opt/init/input.yaml"
set "RC=%ERRORLEVEL%"
if "%RC%"=="0" call :show_urls
exit /b %RC%

:smoke
powershell -NoProfile -Command "try { $r = Invoke-WebRequest -UseBasicParsing '%READY%'; if ($r.StatusCode -ne 200) { exit 1 } } catch { exit 1 }"
if errorlevel 1 (
  echo ERROR: %READY% did not return 200
  exit /b 1
)
echo OK %READY%
call :show_urls
exit /b 0

:test
call :wait_ready
if errorlevel 1 exit /b 1
docker run --rm --network keycloak-local_default ^
  -v "%SCRIPT_DIR%\apitest.py:/opt/apitest.py:ro" ^
  python:3.11-slim ^
  python /opt/apitest.py http://keycloak:8080/auth/ admin admin
exit /b %ERRORLEVEL%

:show_urls
echo.
echo Open in a browser:
echo   Admin console    http://localhost:8180/auth/admin/
echo   Sign in          admin / admin
echo   MOSIP console    http://localhost:8180/auth/admin/mosip/console/    after init or migrate
echo   Account page     http://localhost:8180/auth/realms/mosip/account/   after init or migrate
echo   16 data          see migration.md  ^(run-local.bat migrate^)
echo Captcha keys are local placeholders, so a Google check will not pass.
exit /b 0

:require_migrate_json
if not exist "%MIGRATE_JSON%" (
  echo ERROR: missing %MIGRATE_JSON%
  echo Decrypt the 16.1.1 bundle and copy export\mosip-realm.json there.
  echo Steps: migration.md
  exit /b 1
)
exit /b 0

:migrate
call :require_migrate_json
if errorlevel 1 exit /b 1
if not exist "%JAR%" (
  call :rebuild
  if errorlevel 1 exit /b 1
)
echo Wiping local volumes, then importing mosip-realm.json into Keycloak 26
call :wipe
if errorlevel 1 exit /b 1
call :start
if errorlevel 1 exit /b 1
docker run --rm --network keycloak-local_default ^
  -v "%SCRIPT_DIR%\migrate.py:/opt/migrate.py:ro" ^
  -v "%MIGRATE_JSON%:/data/mosip-realm.json:ro" ^
  python:3.11-slim ^
  python /opt/migrate.py all http://keycloak:8080/auth/ admin admin /data/mosip-realm.json
if errorlevel 1 exit /b 1
call :show_urls
exit /b 0

:migrate_import
call :require_migrate_json
if errorlevel 1 exit /b 1
call :wait_ready
if errorlevel 1 exit /b 1
docker run --rm --network keycloak-local_default ^
  -v "%SCRIPT_DIR%\migrate.py:/opt/migrate.py:ro" ^
  -v "%MIGRATE_JSON%:/data/mosip-realm.json:ro" ^
  python:3.11-slim ^
  python /opt/migrate.py import http://keycloak:8080/auth/ admin admin /data/mosip-realm.json
exit /b %ERRORLEVEL%

:migrate_repair
call :wait_ready
if errorlevel 1 exit /b 1
docker run --rm --network keycloak-local_default ^
  -v "%SCRIPT_DIR%\migrate.py:/opt/migrate.py:ro" ^
  python:3.11-slim ^
  python /opt/migrate.py repair http://keycloak:8080/auth/ admin admin
exit /b %ERRORLEVEL%

:migrate_verify
call :wait_ready
if errorlevel 1 exit /b 1
docker run --rm --network keycloak-local_default ^
  -v "%SCRIPT_DIR%\migrate.py:/opt/migrate.py:ro" ^
  python:3.11-slim ^
  python /opt/migrate.py verify http://keycloak:8080/auth/ admin admin
if errorlevel 1 exit /b 1
call :show_urls
exit /b 0

:stop
pushd "%COMPOSE_DIR%"
docker compose stop
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

:wipe
pushd "%COMPOSE_DIR%"
docker compose down -v
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

:status
pushd "%COMPOSE_DIR%"
docker compose ps
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

:logs
pushd "%COMPOSE_DIR%"
docker compose logs -f
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%

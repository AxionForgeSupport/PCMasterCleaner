; PC Master Cleaner - instalador (Inno Setup). Se compila desde build.ps1 (pasa /DMyAppVersion=...).
; v2.2.0: el instalador pide permiso de administrador (como la app vieja) y se instala en Archivos de programa.
; Si había una copia anterior instalada por usuario (v2.1.x), se desinstala sola antes (tus datos no se tocan).
; Nota: como todo instalador, Inno Setup guarda su propia entrada de «Aplicaciones instaladas» para poder desinstalar.
; La app en sí no escribe en el registro.

#ifndef MyAppVersion
  #define MyAppVersion "2.5.0"
#endif
#define MyAppName "PC Master Cleaner"
#define MyAppExeName "PC Master Cleaner.exe"

[Setup]
AppId={{B3F1C7A9-5D2E-4E8B-9A64-1C7E2D90F3A5}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher=Erick
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=dist\installer\{#MyAppVersion}
OutputBaseFilename=PC Master Cleaner Setup {#MyAppVersion}
SetupIconFile=src\main\resources\icon.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no
VersionInfoVersion={#MyAppVersion}.0

[Languages]
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[InstallDelete]
; Quita la versión anterior de la app y su runtime antes de copiar (no toca tus datos en %LOCALAPPDATA%\PCMasterCleaner)
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "dist\{#MyAppVersion}\*"; DestDir: "{app}"; Excludes: "*.sha256"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "{cm:LaunchProgram,{#MyAppName}}"; Flags: nowait postinstall skipifsilent

[UninstallRun]
; Si activaste la limpieza programada, la tarea de Windows se quita al desinstalar
Filename: "{sys}\schtasks.exe"; Parameters: "/delete /TN ""PC Master Cleaner - Limpieza programada"" /F"; Flags: runhidden; RunOnceId: "QuitarTareaProgramada"

[Code]
{ v2.3.0: el programa se llama «PC Master Cleaner». Si había una copia instalada con el nombre anterior («PC Master Clear 2»),
  se desinstala sola antes de instalar (sus datos y ajustes no se tocan: la app los pasa a la carpeta nueva al abrirse). }
procedure QuitarAnterior(Root: Integer);
var
  S: String;
  Code: Integer;
begin
  if RegQueryStringValue(Root, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{7B6F3C1E-2A84-4C0D-9E52-3D1F8A6B4C27}_is1', 'UninstallString', S) then
    Exec(RemoveQuotes(S), '/VERYSILENT /NORESTART', '', SW_HIDE, ewWaitUntilTerminated, Code);
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
  begin
    QuitarAnterior(HKLM);
    QuitarAnterior(HKCU);
  end;
end;

; The Windows installer: one file with the programs for both kinds of processor. It works for one
; person and in their own folder, so it never asks for an administrator. /S runs it without a window.
;   makensis -DVERSION=2.2.0 -DX64=PROGRAM -DARM64=PROGRAM -DOUT=Fud-AI-Setup.exe installer.nsi
; The paths must be full ones.

Unicode true
SetCompressor /SOLID lzma

!include LogicLib.nsh
!include x64.nsh
!include WinVer.nsh
!include WinMessages.nsh
!include nsDialogs.nsh
!include FileFunc.nsh

!define PROGRAM "fud-ai-desktop.exe"
!define UNINSTALL "Software\Microsoft\Windows\CurrentVersion\Uninstall\Fud AI"
; The program gives its window this class, in crates/desktop/src/windows.rs.
!define WINDOW_CLASS "FudAiDesktop"
; Where Microsoft says to look. Setup is a 32-bit program, so Windows itself adds WOW6432Node.
!define WEBVIEW "Software\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}"
!define WEBVIEW_DOWNLOAD "https://go.microsoft.com/fwlink/p/?LinkId=2124703"

Name "Fud AI"
OutFile "${OUT}"
InstallDir "$LOCALAPPDATA\Programs\Fud AI"
InstallDirRegKey HKCU "${UNINSTALL}" "InstallLocation"
RequestExecutionLevel user
ManifestDPIAware true
Icon "${__FILEDIR__}\..\..\crates\desktop\icons\app.ico"
UninstallIcon "${__FILEDIR__}\..\..\crates\desktop\icons\app.ico"
SetFont "Segoe UI" 9
BrandingText "Version ${VERSION}"
ShowInstDetails nevershow
ShowUninstDetails nevershow
AutoCloseWindow true
AllowSkipFiles off

VIProductVersion "${VERSION}.0"
VIFileVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "Fud AI"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "FileDescription" "Fud AI Setup"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "CompanyName" "Apoorv Darshan"
VIAddVersionKey "LegalCopyright" "MIT License"

Page custom Start
Page instfiles
Page custom Finish FinishLeave
UninstPage custom un.Start
UninstPage instfiles
UninstPage custom un.Finish

Var Diary
Var WebData
Var OpenIt
Var OnDesktop

; The icon on the left, a title and a few lines beside it.
!macro Look TITLE TEXT HEIGHT BUTTON
  nsDialogs::Create 1018
  Pop $0
  ${NSD_CreateIcon} 0 4u 38u 36u ""
  Pop $0
  System::Call 'user32::GetDpiForSystem()i.r1'
  IntOp $1 $1 * 2
  IntOp $1 $1 / 3 ; 64 on a normal screen
  System::Call 'kernel32::GetModuleHandle(p 0)p.r2'
  System::Call 'user32::LoadImage(p r2, p 103, i ${IMAGE_ICON}, i r1, i r1, i 0)p.r2'
  SendMessage $0 ${STM_SETICON} $2 0
  ${NSD_CreateLabel} 48u 4u 218u 18u "${TITLE}"
  Pop $0
  CreateFont $1 "Segoe UI Semibold" 15
  SendMessage $0 ${WM_SETFONT} $1 0
  ${NSD_CreateLabel} 48u 27u 218u ${HEIGHT} "${TEXT}"
  Pop $0
  GetDlgItem $0 $HWNDPARENT 1
  SendMessage $0 ${WM_SETTEXT} 0 "STR:${BUTTON}"
!macroend

; On a last page there is nothing to cancel or go back to.
!macro OneButton
  GetDlgItem $0 $HWNDPARENT 2
  ShowWindow $0 ${SW_HIDE}
  GetDlgItem $0 $HWNDPARENT 3
  ShowWindow $0 ${SW_HIDE}
!macroend

; Both setup and uninstall need the program out of the way.
!macro MakeRoom UN
  ; Closes the window the way its own close button does. It is never ended by force.
  Function ${UN}CloseWindow
    StrCpy $2 0
    ${Do}
      FindWindow $0 "${WINDOW_CLASS}"
      ${If} $0 P= 0
        Return
      ${EndIf}
      ${If} $0 P<> $2
        System::Call 'user32::PostMessage(p r0, i ${WM_CLOSE}, p 0, p 0)'
        StrCpy $2 $0
        StrCpy $1 0
      ${EndIf}
      Sleep 500
      IntOp $1 $1 + 1
      ${If} $1 = 30
        MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "Fud AI is still open. Please close it, then choose Retry." /SD IDCANCEL IDRETRY again
        SetErrorLevel 2
        Quit
        again:
        StrCpy $2 0
      ${EndIf}
    ${Loop}
  FunctionEnd

  ; An AI app may still run the program as its MCP server, without a window. Windows lets a running
  ; program be moved, so it goes to the folder for temporary files and works until that app ends it.
  Function ${UN}MoveProgramAway
    Delete "$TEMP\fud-ai-old-*.tmp"
    StrCpy $1 0
    ${While} ${FileExists} "$INSTDIR\${PROGRAM}"
      ClearErrors
      Delete "$INSTDIR\${PROGRAM}"
      ${IfNot} ${Errors}
        ${Break}
      ${EndIf}
      Sleep 300
      IntOp $1 $1 + 1
      ${If} $1 >= 10 ; the window needs a moment to end
        System::Call 'kernel32::GetTickCount()i.r2'
        ClearErrors
        Rename "$INSTDIR\${PROGRAM}" "$TEMP\fud-ai-old-$2.tmp"
        ${If} ${Errors}
          MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "Another app is still using Fud AI, such as an AI app it is connected to. Please close that app, then choose Retry." /SD IDCANCEL IDRETRY again
          SetErrorLevel 2
          Quit
          again:
          StrCpy $1 0
        ${EndIf}
      ${EndIf}
    ${EndWhile}
  FunctionEnd
!macroend
!insertmacro MakeRoom ""
!insertmacro MakeRoom "un."

; Puts the version of WebView2 in $0, or nothing.
Function FindWebView
  ReadRegStr $0 HKLM "${WEBVIEW}" "pv"
  ${If} $0 == ""
  ${OrIf} $0 == "0.0.0.0"
    ReadRegStr $0 HKCU "${WEBVIEW}" "pv"
  ${EndIf}
  ${If} $0 == "0.0.0.0"
    StrCpy $0 ""
  ${EndIf}
FunctionEnd

; WebView2 draws the page inside the window. Windows 11 has it, some Windows 10 don't.
Function GetWebView
  Call FindWebView
  ${If} $0 != ""
    Return
  ${EndIf}
  DetailPrint "Getting WebView2 from Microsoft. This can take a few minutes."
  InitPluginsDir
  nsExec::Exec '"$WINDIR\Sysnative\curl.exe" --fail --silent --location --proto =https --proto-redir =https --retry 3 --max-time 300 --output "$PLUGINSDIR\WebView2.exe" "${WEBVIEW_DOWNLOAD}"'
  Pop $0
  ${If} $0 == 0
    ExecWait '"$PLUGINSDIR\WebView2.exe" /silent /install'
  ${EndIf}
  Call FindWebView
  ${If} $0 == ""
    MessageBox MB_OK|MB_ICONEXCLAMATION "Fud AI is installed, but it also needs WebView2 from Microsoft, and getting that didn't work.$\r$\n$\r$\nCheck your internet connection and run this setup again. You can also get it yourself from ${WEBVIEW_DOWNLOAD}" /SD IDOK
  ${EndIf}
FunctionEnd

Function .onInit
  ${IfNot} ${AtLeastWin10}
  ${OrIfNot} ${RunningX64}
    MessageBox MB_OK|MB_ICONSTOP "Fud AI needs a 64-bit Windows 10 or newer." /SD IDOK
    SetErrorLevel 2
    Quit
  ${EndIf}
FunctionEnd

Section
  Call CloseWindow
  Call MoveProgramAway
  SetOutPath "$INSTDIR"
  ${If} ${IsNativeARM64}
    File "/oname=${PROGRAM}" "${ARM64}"
  ${Else}
    File "/oname=${PROGRAM}" "${X64}"
  ${EndIf}
  File "/oname=LICENSE.txt" "${__FILEDIR__}\..\..\..\plugins\fud-ai\server\LICENSE"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\Fud AI.lnk" "$INSTDIR\${PROGRAM}"

  WriteRegStr HKCU "${UNINSTALL}" "DisplayName" "Fud AI"
  WriteRegStr HKCU "${UNINSTALL}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL}" "Publisher" "Apoorv Darshan"
  WriteRegStr HKCU "${UNINSTALL}" "DisplayIcon" "$INSTDIR\${PROGRAM}"
  WriteRegStr HKCU "${UNINSTALL}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${UNINSTALL}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegStr HKCU "${UNINSTALL}" "URLInfoAbout" "https://www.fud-ai.app"
  WriteRegStr HKCU "${UNINSTALL}" "URLUpdateInfo" "https://www.fud-ai.app/download"
  WriteRegStr HKCU "${UNINSTALL}" "HelpLink" "https://github.com/apoorvdarshan/fud-ai/issues"
  WriteRegDWORD HKCU "${UNINSTALL}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL}" "NoRepair" 1
  ${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
  WriteRegDWORD HKCU "${UNINSTALL}" "EstimatedSize" $0

  Call GetWebView
SectionEnd

Function Start
  !insertmacro Look "Install Fud AI" "Log your food and count calories in a window of its own, with your own AI.$\r$\n$\r$\nIt is installed just for you, so no administrator is needed. If Fud AI is open, it closes first." 96u "Install"
  nsDialogs::Show
FunctionEnd

Function Finish
  !insertmacro Look "Fud AI is ready" "You find it in the Start menu." 14u "Done"
  !insertmacro OneButton
  ${NSD_CreateCheckbox} 48u 50u 218u 12u "Open Fud AI"
  Pop $OpenIt
  ${NSD_Check} $OpenIt
  ${NSD_CreateCheckbox} 48u 66u 218u 12u "Put a shortcut on the desktop"
  Pop $OnDesktop
  nsDialogs::Show
FunctionEnd

Function FinishLeave
  ${NSD_GetState} $OnDesktop $0
  ${If} $0 = ${BST_CHECKED}
    CreateShortcut "$DESKTOP\Fud AI.lnk" "$INSTDIR\${PROGRAM}"
  ${EndIf}
  ${NSD_GetState} $OpenIt $0
  ${If} $0 = ${BST_CHECKED}
    Exec '"$INSTDIR\${PROGRAM}"'
  ${EndIf}
FunctionEnd

Function un.onInit
  ; The same places as in crates/types/src/lib.rs and crates/desktop/src/windows.rs.
  ReadEnvStr $Diary "FUD_AI_HOME"
  StrCpy $WebData "$Diary\WebView"
  ${If} $Diary == ""
    StrCpy $Diary "$APPDATA\fud-ai"
    StrCpy $WebData "$LOCALAPPDATA\Fud AI\WebView"
  ${EndIf}
FunctionEnd

Section "Uninstall"
  Call un.CloseWindow
  Call un.MoveProgramAway
  Delete "$INSTDIR\LICENSE.txt"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\Fud AI.lnk"
  Delete "$DESKTOP\Fud AI.lnk"
  DeleteRegKey HKCU "${UNINSTALL}"

  ; Only the window's own data. WebView2 lets go of it a moment after the window closed.
  StrCpy $1 0
  ${DoWhile} ${FileExists} "$WebData\*.*"
    RMDir /r "$WebData"
    ${If} $1 = 20
      ${Break}
    ${EndIf}
    Sleep 500
    IntOp $1 $1 + 1
  ${Loop}
  RMDir "$LOCALAPPDATA\Fud AI"
SectionEnd

Function un.Start
  !insertmacro Look "Uninstall Fud AI" "Your food diary and settings stay on this computer, in this folder:$\r$\n$Diary$\r$\n$\r$\nIf Fud AI is open, it closes first." 96u "Uninstall"
  nsDialogs::Show
FunctionEnd

Function un.Finish
  !insertmacro Look "Fud AI is uninstalled" "Your food diary and settings are still in this folder:$\r$\n$Diary$\r$\n$\r$\nDelete that folder too if you no longer want them." 96u "Done"
  !insertmacro OneButton
  nsDialogs::Show
FunctionEnd

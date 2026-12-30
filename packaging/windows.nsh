; Программа и libmpv только 64-битные: на 32-битной Windows установщик говорит об этом, а не ставит то, что не запустится.
!macro NSIS_HOOK_PREINSTALL
  ${IfNot} ${RunningX64}
    ${If} $LANGUAGE == 1049
      MessageBox MB_OK|MB_ICONSTOP "Нужна 64-битная Windows 10 или 11. На этом компьютере Windows 32-битная." /SD IDOK
    ${Else}
      MessageBox MB_OK|MB_ICONSTOP "64-bit Windows 10 or 11 is required. This computer runs 32-bit Windows." /SD IDOK
    ${EndIf}
    Quit
  ${EndIf}
!macroend

# Sends real key messages to one game window (not to the focused one): postkey.ps1 <hwnd> <vk:scan:down|up|tap> ...
$src = '[DllImport("user32.dll")] public static extern bool PostMessage(System.IntPtr h, uint m, System.IntPtr w, System.IntPtr l);'
$t = Add-Type -MemberDefinition $src -Name W -Namespace K -PassThru
$h = [IntPtr][int64]$args[0]
foreach ($a in $args[1..($args.Length - 1)]) {
  $p = $a.Split(':'); $vk = [Convert]::ToInt32($p[0], 16); $sc = [Convert]::ToInt32($p[1], 16)
  $down = [IntPtr][int64](1 -bor ($sc -shl 16)); $up = [IntPtr][int64](([int64]0xC0000001) -bor ([int64]$sc -shl 16))
  if ($p[2] -ne 'up') { [void]$t::PostMessage($h, 0x100, [IntPtr]$vk, $down) }
  if ($p[2] -eq 'tap') { Start-Sleep -Milliseconds 120 }
  if ($p[2] -ne 'down') { [void]$t::PostMessage($h, 0x101, [IntPtr]$vk, $up) }
  Start-Sleep -Milliseconds 120
}

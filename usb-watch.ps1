$TrapOid = "1.3.6.1.4.1.53864.0.1"

function Send-Trap($action, $drive) {
    $time = (Get-Date).ToString("s")
    $driveValue = $drive.TrimEnd('\')

    Write-Host "EVENT: $action drive=$driveValue time=$time"

    $cmd = @(
        "exec","snmp-tools","snmptrap",
        "-v2c","-c","public","snmp-manager:1162",
        "0",
        $TrapOid,
        "1.3.6.1.4.1.53864.1.1.0","s",$action,
        "1.3.6.1.4.1.53864.1.2.0","s",$driveValue,
        "1.3.6.1.4.1.53864.1.3.0","s",$time
    )

    docker @cmd
}

Write-Host "Watching drive letter changes... (CTRL+C to stop)"

$prev = Get-PSDrive -PSProvider FileSystem |
        Where-Object { $_.Name -match '^[A-Z]$' } |
        Select-Object -ExpandProperty Name

while ($true) {
    Start-Sleep -Seconds 1

    $now = Get-PSDrive -PSProvider FileSystem |
            Where-Object { $_.Name -match '^[A-Z]$' } |
            Select-Object -ExpandProperty Name

    $added = Compare-Object $prev $now |
            Where-Object { $_.SideIndicator -eq "=>" } |
            Select-Object -ExpandProperty InputObject

    $removed = Compare-Object $prev $now |
            Where-Object { $_.SideIndicator -eq "<=" } |
            Select-Object -ExpandProperty InputObject

    foreach ($d in $added) {
        Send-Trap "insert" "${d}:"
    }

    foreach ($d in $removed) {
        Send-Trap "remove" "${d}:"
    }

    $prev = $now
}
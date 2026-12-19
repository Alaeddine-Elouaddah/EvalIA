param([string]$BaseUrl = 'http://127.0.0.1:8080')
$ErrorActionPreference = 'Stop'
Invoke-RestMethod -Uri "$BaseUrl/evalia/api/ping" -TimeoutSec 10

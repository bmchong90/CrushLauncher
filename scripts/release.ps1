<#
.SYNOPSIS
  Tags the current commit v<Version> and pushes the tag; GitHub Actions builds and publishes the release.
.EXAMPLE
  .\scripts\release.ps1 -Version 1.2.3
#>
param(
    [Parameter(Mandatory = $true)][string]$Version
)
$ErrorActionPreference = 'Stop'

if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Version must look like 1.2.3 (got '$Version')." }
$tag = "v$Version"

Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    if (git status --porcelain) { throw 'Working tree is not clean. Commit or stash your changes first.' }
    if (git tag --list $tag) { throw "Tag $tag already exists." }

    git tag $tag
    if ($LASTEXITCODE -ne 0) { throw 'git tag failed.' }
    git push origin $tag
    if ($LASTEXITCODE -ne 0) {
        git tag -d $tag | Out-Null
        throw 'git push failed; the local tag was removed.'
    }
    Write-Host "Pushed $tag. Watch the build: https://github.com/bmchong90/CrushLauncher/actions"
    & "$PSScriptRoot\publish-release.ps1" -Version $Version
}
finally {
    Pop-Location
}

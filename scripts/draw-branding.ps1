# Draw the Guardian branding from geometric paths and Windows typography.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
Get-Command cwebp -ErrorAction Stop | Out-Null
$root = Split-Path -Parent $PSScriptRoot
$paper = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml('#F5F5F5'))
$ink = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml('#171717'))
$gray = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml('#B8B8B8'))
$line = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml('#404040'))

function Draw-Shield([Drawing.Graphics]$graphics, [float]$x, [float]$y, [float]$size) {
    $state = $graphics.Save()
    try {
        $graphics.TranslateTransform($x, $y)
        $graphics.ScaleTransform($size / 100, $size / 100)
        [Drawing.PointF[]]$outline = @(
            [Drawing.PointF]::new(50, 4), [Drawing.PointF]::new(91, 22),
            [Drawing.PointF]::new(91, 63), [Drawing.PointF]::new(81, 78),
            [Drawing.PointF]::new(50, 97), [Drawing.PointF]::new(19, 78),
            [Drawing.PointF]::new(9, 63), [Drawing.PointF]::new(9, 22)
        )
        $graphics.FillPolygon($paper, $outline)
        # Three lines of audit history and a square marking the selected row.
        $graphics.FillRectangle($ink, 31, 32, 38, 8)
        $graphics.FillRectangle($ink, 31, 47, 28, 8)
        $graphics.FillRectangle($ink, 31, 62, 20, 8)
        $graphics.FillRectangle($ink, 63, 47, 8, 8)
    } finally {
        $graphics.Restore($state)
    }
}

function Export-Art([string]$file, [int]$width, [int]$height, [scriptblock]$draw) {
    $bitmap = [Drawing.Bitmap]::new($width, $height, [Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $graphics = [Drawing.Graphics]::FromImage($bitmap)
    try {
        $graphics.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $graphics.TextRenderingHint = [Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $graphics.Clear($ink.Color)
        & $draw $graphics
        $destination = Join-Path $root $file
        if ($file.EndsWith('.webp')) {
            $source = Join-Path ([IO.Path]::GetTempPath()) ("guardian-{0}.png" -f [guid]::NewGuid())
            try {
                $bitmap.Save($source, [Drawing.Imaging.ImageFormat]::Png)
                & cwebp -quiet -lossless $source -o $destination
                if ($LASTEXITCODE -ne 0) { throw "Unable to encode $file" }
            } finally {
                if (Test-Path -LiteralPath $source) { Remove-Item -LiteralPath $source }
            }
        } else {
            $bitmap.Save($destination, [Drawing.Imaging.ImageFormat]::Png)
        }
    } finally {
        $graphics.Dispose()
        $bitmap.Dispose()
    }
}

try {
    Export-Art 'src/main/resources/assets/guardian/icon.png' 256 256 {
        param($g)
        Draw-Shield $g 28 26 200
    }
    Export-Art 'docs/assets/guardian-header.webp' 1500 500 {
        param($g)
        Draw-Shield $g 145 110 280
        $g.FillRectangle($line, 478, 130, 3, 240)
        $title = [Drawing.Font]::new('Segoe UI', 139, [Drawing.FontStyle]::Bold, [Drawing.GraphicsUnit]::Pixel)
        $subtitle = [Drawing.Font]::new('Segoe UI', 31, [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
        try {
            $g.DrawString('GUARDIAN', $title, $paper, 530, 108, [Drawing.StringFormat]::GenericTypographic)
            $g.DrawString('SERVER AUDIT LOG  /  ROLLBACK  /  INVENTORY RECOVERY', $subtitle, $gray, 537, 300, [Drawing.StringFormat]::GenericTypographic)
        } finally {
            $title.Dispose()
            $subtitle.Dispose()
        }
    }
} finally {
    $paper.Dispose()
    $ink.Dispose()
    $gray.Dispose()
    $line.Dispose()
}

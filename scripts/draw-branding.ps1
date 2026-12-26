$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$root = Split-Path $PSScriptRoot
$black = [Drawing.Brushes]::Black
$white = [Drawing.Brushes]::White
function Draw-Guardian([int]$size) {
    $bitmap = [Drawing.Bitmap]::new($size,$size)
    $g = [Drawing.Graphics]::FromImage($bitmap)
    # A 64-unit coordinate system with the reference thumbnail's 94 by 86 footprint.
    $g.PixelOffsetMode = 'Half'
    $g.TranslateTransform(0, [float]($size*0.07))
    $g.ScaleTransform(($size/64),($size*0.86/56))
    $g.SmoothingMode='AntiAlias'
    $p=[Drawing.Drawing2D.GraphicsPath]::new()
    $p.AddBezier(32,0,23,5,14,8,2,10)
    $p.AddBezier(2,10,2,32,12,48,32,56)
    $p.AddBezier(32,56,52,48,62,32,62,10)
    $p.AddBezier(62,10,50,8,41,5,32,0)
    $p.CloseFigure()
    $g.FillPath($black,$p)
    $st=$g.Save()
    $g.TranslateTransform(3.73333,4)
    $g.ScaleTransform(0.883333,0.857143)
    $g.FillPath($white,$p)
    $g.Restore($st)
    $p.Dispose()

    # The counterclockwise arc meets the arrowhead at its base.
    $ring = [Drawing.Pen]::new($black,3.8)
    $ring.StartCap = 'Round'
    $g.DrawArc($ring,19,13,26,26,133,-293)
    $ring.Dispose()
    $g.FillPolygon($black,[Drawing.PointF[]]@(
        [Drawing.PointF]::new(13.5,20.5),
        [Drawing.PointF]::new(26.5,20.5),
        [Drawing.PointF]::new(20,27)))
    $hands = [Drawing.Pen]::new($black,3.3)
    $hands.StartCap = $hands.EndCap = 'Round'
    $hands.LineJoin = 'Round'
    $g.DrawLines($hands,[Drawing.PointF[]]@(
        [Drawing.PointF]::new(32,19.5),
        [Drawing.PointF]::new(32,26),
        [Drawing.PointF]::new(38,30)))
    $hands.Dispose()
    $g.Dispose()
    return $bitmap
}
function Save-Asset($image,$file) {
    $path = Join-Path $root $file
    if ($file.EndsWith('.webp')) {
        # Install the encoder with npm install --prefix build/branding sharp.
        $env:NODE_PATH = Join-Path $root 'build/branding/node_modules'
        $stream = [IO.MemoryStream]::new()
        $image.Save($stream,[Drawing.Imaging.ImageFormat]::Png)
        [Convert]::ToBase64String($stream.ToArray()) | node -e 'require("sharp")(Buffer.from(require("fs").readFileSync(0,"utf8"),"base64")).webp({lossless:true}).toFile(process.argv[1]).catch(e=>{console.error(e);process.exitCode=1})' $path
        $stream.Dispose()
        if ($LASTEXITCODE) { throw "WebP encoding failed for $path" }
    } else {
        $image.Save($path,[Drawing.Imaging.ImageFormat]::Png)
    }
}
$icon = Draw-Guardian 256
Save-Asset $icon 'docs/assets/guardian-logo.webp'
Save-Asset $icon 'src/main/resources/assets/guardian/icon.png'
$large = Draw-Guardian 1024
Save-Asset $large 'docs/assets/guardian-logo-1024.webp'
$banner = [Drawing.Bitmap]::new(1280,400)
$g = [Drawing.Graphics]::FromImage($banner)
$g.DrawImageUnscaled($icon,60,72)
$g.SmoothingMode = 'AntiAlias'
$path = [Drawing.Drawing2D.GraphicsPath]::new()
$font = [Drawing.FontFamily]::new('Arial Black')
$path.FillMode = 'Winding'
$path.AddString('GUARDIAN',$font,0,150,[Drawing.PointF]::Empty,[Drawing.StringFormat]::GenericTypographic)
$bounds = $path.GetBounds()
$m = [Drawing.Drawing2D.Matrix]::new()
$m.Translate(372,142)
$m.Scale((844/$bounds.Width),(116/$bounds.Height))
$m.Translate(-$bounds.X,-$bounds.Y)
$path.Transform($m)
$pen = [Drawing.Pen]::new([Drawing.Color]::Black,22)
$pen.LineJoin = 'Round'
$g.DrawPath($pen,$path)
$g.FillPath($white,$path)
Save-Asset $banner 'docs/assets/guardian-header.webp'
foreach ($item in $icon,$large,$banner,$g,$pen,$m,$path,$font) { $item.Dispose() }

"""iPhone sürümünün simgelerinden Android simgelerini, activity-alias satırlarını ve simge adlarını üretir."""
import pathlib, re
from PIL import Image, ImageDraw, ImageFilter, ImageFont

kok = pathlib.Path(__file__).resolve().parents[2]
res = kok / "Android/app/src/main/res"
kimlikler = []
# Televizyonun ana ekranında simge yerine afiş görünür: zemin simgenin renginde, solda simge, sağda ad.
yazi = Image.new("RGBA", (336, 200)); harf = ImageFont.truetype(str(res / "font/yuvarlak_kalin.ttf"), 92)
for satir, kelime in enumerate(("Olc", "Stream")): ImageDraw.Draw(yazi).text((8, satir * 94 - 18), kelime, font=harf, fill="white")
yazi.save(res / "drawable-nodpi/afis_yazi.webp", lossless=True)
def zemin(resim, kutu):
    """Yazı üstünde okunsun diye koyultulmuş ortalama renk."""
    r, g, b = resim.crop(kutu).resize((1, 1), Image.BOX).getpixel((0, 0)); oran = min(1, 105 / max(1, 0.3 * r + 0.59 * g + 0.11 * b)) * 0.9
    return "#%02X%02X%02X" % tuple(round(x * oran) for x in (r, g, b))
for klasor in sorted((kok / "OlcStream/App/Assets.xcassets").glob("AppIcon*.appiconset")):
    ad = klasor.name.removeprefix("AppIcon").removeprefix("-").removesuffix(".appiconset") or "mor"
    kimlik = ad.replace("-", "_").replace("Koyu", "_koyu").lower()
    dosyalar = sorted(klasor.glob("*.png"))
    if not dosyalar: continue
    resim = Image.open(next((d for d in dosyalar if "koyu" not in d.name.lower() and "dark" not in d.name.lower()), dosyalar[0])).convert("RGB")
    # Android simgenin yalnızca ortadaki 72/108'ini gösterir, kalanı kayınca görünen zemindir.
    tam = resim.resize((432, 432), Image.LANCZOS).filter(ImageFilter.GaussianBlur(14))
    tam.paste(resim.resize((304, 304), Image.LANCZOS), (64, 64))
    tam.save(res / f"drawable-nodpi/tam_{kimlik}.webp", quality=82, method=6)
    kucuk = resim.resize((192, 192), Image.LANCZOS).convert("RGBA")
    maske = Image.new("L", (768, 768)); ImageDraw.Draw(maske).rounded_rectangle((0, 0, 767, 767), 170, fill=255)
    kucuk.putalpha(maske.resize((192, 192), Image.LANCZOS))
    kucuk.save(res / f"drawable-nodpi/kucuk_{kimlik}.webp", quality=82, method=6)
    (res / f"mipmap-anydpi-v26/ikon_{kimlik}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/simge_zemin" />
    <foreground android:drawable="@drawable/tam_{kimlik}" />
</adaptive-icon>
''')
    w, h = resim.size
    if kimlik != "mor": (res / f"drawable/afis_{kimlik}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:width="320dp" android:height="180dp"><shape><gradient android:angle="270" android:startColor="{zemin(resim, (0, 0, w, h // 3))}" android:endColor="{zemin(resim, (0, h * 2 // 3, w, h))}" /></shape></item>
    <item android:width="116dp" android:height="116dp" android:left="16dp" android:top="32dp" android:drawable="@drawable/kucuk_{kimlik}" />
    <item android:width="168dp" android:height="100dp" android:left="142dp" android:top="40dp" android:drawable="@drawable/afis_yazi" />
</layer-list>
''')
    kimlikler.append(kimlik)
(res / "values/simgeler.xml").write_text('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + "".join(f'    <item name="ikon_{k}" type="mipmap">@drawable/kucuk_{k}</item>\n' for k in kimlikler) + "</resources>\n")
manifest = kok / "Android/app/src/main/AndroidManifest.xml"
satirlar = "".join(f'''        <activity-alias android:name=".simge.{k}" android:enabled="{'true' if k == 'mor' else 'false'}" android:exported="true" android:icon="@mipmap/ikon_{k}"{'' if k == 'mor' else f' android:banner="@drawable/afis_{k}"'} android:targetActivity=".MainActivity">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity-alias>
''' for k in kimlikler)
metin = manifest.read_text()
metin = re.sub(r"        <!-- simgeler -->.*<!-- simgeler bitti -->\n", "", metin, flags=re.S)
ana = metin.index("        </activity>\n") + len("        </activity>\n")
manifest.write_text(metin[:ana] + "        <!-- simgeler -->\n" + satirlar + "        <!-- simgeler bitti -->\n" + metin[ana:])
adlar = "".join(f'    "{k}" to R.drawable.kucuk_{k},\n' for k in kimlikler)
(kok / "Android/app/src/main/kotlin/com/olcayaksoy01/olcstream/ui/IconPictures.kt").write_text(f'''package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.R

/** Simgelerin seçim sayfasındaki resimleri. Bu dosyayı Android/deneme/simgeler.py üretir. */
val iconPictures: Map<String, Int> = mapOf(
{adlar})
''')
print(len(kimlikler), kimlikler)

"""Yayımlanacak APK'yı sanal telefonda dışarıdan kullanır: düğmelere dokunur, yazı yazar, ekranı okur ve resmini çeker."""
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.olcayaksoy01.olcstream"
shots = Path(sys.argv[2])
shots.mkdir(parents=True, exist_ok=True)
count = 0


def adb(*command, **options):
    # Sanal cihazın bağlantısı kimi zaman takılır. Uygulama donduysa aşağıda ANR kaydından anlaşılır.
    for attempt in range(2):
        try: return subprocess.run(["adb", *command], capture_output=True, timeout=60, **options).stdout
        except subprocess.TimeoutExpired:
            print("· adb yanıt vermedi:", *command[:4], flush=True)
            if attempt: raise AssertionError(f"adb iki kez yanıt vermedi: {command[:4]}")
            subprocess.run(["adb", "reconnect"], capture_output=True, timeout=30); time.sleep(5)


def shell(*command):
    return adb("shell", *command).decode(errors="replace")


def nodes():
    found = read_nodes()
    # Sanal telefonun yavaş ana ekranı "yanıt vermiyor" penceresiyle öne geçebilir.
    for text, _, bounds, _ in found:
        if text == "Wait":
            shell("input", "tap", *map(str, center(bounds))); time.sleep(1)
            return read_nodes()
    return found


def read_nodes():
    for _ in range(8):
        shell("rm", "-f", "/sdcard/ekran.xml")
        shell("uiautomator", "dump", "/sdcard/ekran.xml")
        text = adb("exec-out", "cat", "/sdcard/ekran.xml").decode(errors="replace")
        if text.startswith("<?xml"):
            return [(node.get("text") or "", node.get("content-desc") or "", node.get("bounds"), node.get("class")) for node in ET.fromstring(text).iter("node")]
        time.sleep(0.7)
    return []


def center(bounds):
    left, top, right, bottom = map(int, re.findall(r"-?\d+", bounds))
    return (left + right) // 2, (top + bottom) // 2


def find(pattern, wait=15):
    end = time.time() + wait
    while True:
        for text, label, bounds, _ in nodes():
            if re.search(pattern, text) or re.search(pattern, label):
                return text or label, center(bounds)
        if time.time() > end:
            raise AssertionError(f"Ekranda yok: {pattern}")
        time.sleep(0.5)


def tap(pattern, wait=15):
    _, (x, y) = find(pattern, wait)
    shell("input", "tap", str(x), str(y))
    time.sleep(0.8)


def hide_keyboard():
    """Geri tuşu yalnızca klavye açıkken basılır, yoksa sayfayı kapatır."""
    if "mInputShown=true" in shell("dumpsys", "input_method"):
        shell("input", "keyevent", "4")
        time.sleep(1)


def write(index, text):
    fields = [node for node in nodes() if node[3] == "android.widget.EditText"]
    x, y = center(fields[index][2])
    shell("input", "tap", str(x), str(y))
    time.sleep(0.5)
    shell("input", "text", text)
    time.sleep(0.5)
    hide_keyboard()


def shot(name):
    global count
    count += 1
    (shots / f"{count:02}-{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def player_says(pattern, wait=40, taps=False):
    """Görüntünün altındaki "hesap · 1280x720 · oynatıcı" yazısı. Düğmeler gizlendiyse yeniden açılır."""
    end = time.time() + wait
    while time.time() < end:
        for text, label, bounds, _ in nodes():
            if re.search(pattern, text) or re.search(pattern, label):
                if taps: shell("input", "tap", *map(str, center(bounds)))
                return text or label
        size = re.findall(r"\d+", shell("wm", "size").splitlines()[-1])
        if not any("Seçenekler" in node[1] for node in nodes()):
            shell("input", "tap", str(int(size[0]) // 2), str(int(int(size[1]) * 0.13)))
        time.sleep(1)
    log = "\n".join(re.sub(r"https?://\S+", "<adres>", line) for line in adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace").splitlines()[-12:])
    raise AssertionError(f"Oynatıcı bunu göstermedi: {pattern}. Ekranda: {[n[0] or n[1] for n in nodes() if n[0] or n[1]]}\n{log}")


def start():
    shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")


def restart():
    shell("am", "force-stop", PACKAGE); start(); time.sleep(3)


def back():
    shell("input", "keyevent", "4")
    time.sleep(1)


def scroll_to(pattern, tries=12):
    """Uzun sayfada yazı görünene kadar önce aşağı, sonra yukarı kaydırır."""
    width, height = map(int, re.findall(r"\d+", shell("wm", "size").splitlines()[-1]))
    before = None
    way = (0.72, 0.38)
    for _ in range(tries * 2):
        seen = nodes()
        for text, label, bounds, _ in seen:
            if re.search(pattern, text) or re.search(pattern, label):
                x, y = center(bounds)
                # Alttaki sekme çubuğunun altında kalan satıra basılamaz.
                if y < height * 0.86: return x, y
        if seen == before:
            if way[0] < way[1]: break
            way = way[::-1]
        before = seen
        shell("input", "swipe", str(width // 2), str(int(height * way[0])), str(width // 2), str(int(height * way[1])), "300")
        time.sleep(0.8)
    raise AssertionError(f"Kaydırınca da yok: {pattern}. Ekranda: {[n[0] or n[1] for n in nodes() if n[0] or n[1]]}")


def open_row(pattern):
    shell("input", "tap", *map(str, scroll_to(pattern)))
    time.sleep(1.2)


def alive(place):
    log = adb("logcat", "-d", "-b", "crash").decode(errors="replace")
    assert PACKAGE not in log, f"{place} açılınca uygulama kapandı:\n{log[-5000:]}"


def send_backup(data):
    """Dosyayı, telefondaki tarayıcı gibi uygulamanın gösterdiği adrese yollar."""
    port, code = re.search(r"http://[\d.]+:(\d+)/(\d+)", find(r"^http://[\d.]+:\d+/\d+$", 20)[0]).groups()
    adb("forward", "tcp:9797", f"tcp:{port}")
    page = urllib.request.urlopen(f"http://127.0.0.1:9797/{code}", timeout=20).read().decode()
    assert "Dosyayı seç" in page
    try:
        urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:9797/{code}", b"yedek olmayan dosya"), timeout=20)
        raise AssertionError("Yedek olmayan dosya kabul edildi")
    except urllib.error.HTTPError as error:
        assert error.code == 400
    print("·", urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:9797/{code}", data), timeout=30).read().decode())


SETTINGS = [
    ("^Hesaplar", "hesaplar"), ("^Kategoriler", "kategoriler"), ("^Profiller", "profiller"), ("^Çocuk modu", "cocuk"), ("^Eklentiler", "eklentiler"),
    ("^Oynatıcı: ", "oynatici"), ("^Oynatma ve Canlı", "oynatma"), ("^Saat ve hava", "hava-ayar"), ("^Altyazı", "altyazi"), ("^Film bilgisi", "film-bilgileri"), ("^Trakt", "trakt"), ("^Listeler", "listeler"),
    ("^Görünüm$", "gorunum"), ("^Simge menüsü", "simge-menusu"), ("^Widget'lar", "widgetlar"), ("^Bildirimler", "bildirimler"), ("^Erişilebilirlik", "erisilebilirlik"),
    ("^Yedekle ve geri", "yedekle"), ("^Hakkında", "hakkinda")]
DISCOVER = [
    ("^Ne izlesem", "ne-izlesem"), ("^İzleme istatistik", "istatistik"), ("^Takip ettiklerim", "takip"), ("^Takvim", "takvim"), ("^Spor radarı", "spor"), ("^Hava durumu", "hava"), ("^TV rehberi", "rehber"),
    ("^Ücretsiz filmler", "ucretsiz-filmler"), ("^Ücretsiz canlı TV", "ucretsiz-canli"), ("^YouTube canlı", "youtube"), ("^Resmî YouTube", "resmi"), ("^Kameralar", "kameralar")]


def open_pages(tab, pages, prefix, wait):
    """Sayfaları tek tek açar. Biri açılmazsa ötekilere devam eder."""
    tap(tab)
    failed = []
    for pattern, name in pages:
        try: open_row(pattern); time.sleep(wait); shot(prefix + name); alive(name); back()
        except AssertionError as error:
            failed.append(f"{name}: {error}"); shot("HATA-" + name); adb("logcat", "-b", "crash", "-c"); restart(); tap(tab)
    assert not failed, "\n".join(failed)
    print("✓ açılan sayfa:", len(pages))


def settings_steps():
    time.sleep(3); shot("ana-sayfa-kartlar")
    open_pages("^Ayarlar$", SETTINGS, "ayar-", 1)


def discover_steps():
    open_pages("^Keşfet$", DISCOVER, "kesfet-", 3)


def live_steps():
    tap("^Canlı$"); tap("^Bütün kategoriler$"); time.sleep(1); shot("kategoriler"); tap("^Çoklu ekran$"); time.sleep(1); shot("coklu-ekran"); alive("çoklu ekran"); back()
    tap(r"^Ulusal\s+\d"); tap("^Deneme 1"); player_says("ExoPlayer"); player_says("^Seçenekler$", taps=True); time.sleep(1); shot("secenekler"); alive("seçenekler"); back()


def profile_steps():
    """İkinci profil kendi favorileriyle açılır, açılışta sorulur, silinince ilk profil döner."""
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Profiller: Ben"); open_row("^Profil ekle$"); write(0, "Deniz"); shot("profil-yeni"); open_row("^Kaydet$"); time.sleep(1)
    open_row("^Deniz$"); open_row("^Açılışta profil sor$"); shot("profiller")
    restart(); find("^Kim izliyor", 20); shot("kim-izliyor"); tap("^Deniz$"); find("Ne izlemeli|Yeni eklenen", 30); time.sleep(2)
    assert not [n for n in nodes() if n[0] == "Favori kanallar"], "Yeni profilde eski favoriler var"
    tap("^Ayarlar$"); find("^Profiller: Deniz$", 10); open_row("^Profiller"); open_row("^Açılışta profil sor$"); open_row("^Deniz profilini düzenle"); open_row("^Profili sil$"); tap("^Profili sil$"); time.sleep(2)
    back(); find("^Profiller: Ben$", 10); back(); alive("profiller"); print("✓ profiller")


def name_steps():
    """Kanalın adı değişir, filmin adından söz silinir, kurala uyanlar akıllı listede toplanır, yapım elle seçilir."""
    tap("^Canlı$"); tap(r"^Ulusal\s+\d"); tap("^Deneme MPEG2$"); time.sleep(3); tap("^Yeniden adlandır$"); shot("yeniden-adlandir"); write(0, "X"); tap("^Kaydet$"); time.sleep(1)
    shot("yeni-ad"); assert [n for n in nodes() if "X" in n[0] and "Deneme MPEG" in n[0].replace("X", "")], "Kanalın adı değişmedi"
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Listeler$"); open_row("^Silinecek kelimeler"); write(0, "Dolby"); tap("^Ekle$"); time.sleep(1); shot("kelimeler"); back(); back(); back()
    tap("^Film$"); open_row("^Akıllı liste ekle"); write(0, "Secmeler"); tap("^8$"); shot("akilli-kural"); tap("^Kaydet$"); time.sleep(1)
    open_row("^Secmeler$"); find("^Film (8|9|18|19)$", 15); shot("akilli-liste"); tap("^Film (8|9|18|19)$"); open_row("^Eşleşmeyi düzelt"); time.sleep(4); shot("eslesme")
    back(); back(); back(); tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Oynatma ve Canlı"); open_row("^Canlı TV bilgi barı"); shot("bilgi-bari"); back(); back(); back()
    alive("adlar"); print("✓ adlar ve akıllı liste")


def guide_steps():
    """Yayın akışında ülke seçilir, adresi listeye kendiliğinden eklenir, kapatınca kalkar."""
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Oynatma ve Canlı"); open_row("^Kendi yayın akışı"); tap("^Ülke seç$"); tap("^S Sport Plus$"); time.sleep(6); shot("ulke-sec")
    print("  akış:", [n[0] for n in nodes() if re.search(r"^\d+ kanal$|İndiriliyor|Sunucu|bağlan", n[0])])
    back(); find("^epg_ripper_SSPORTPLUS1", 10); shot("yayin-akislari"); tap("^Ülke seç$"); tap("^S Sport Plus$"); back(); time.sleep(1)
    assert not [n for n in nodes() if "epg_ripper" in n[0]], "Kapatılan ülkenin akışı duruyor"
    back(); back(); back(); alive("ülke seç"); print("✓ yayın akışında ülke seçildi")


def language_steps():
    """Dil ayarlardan değişir, uygulama o dilde yeniden açılır."""
    def choose(row, name, settings):
        tap(row); open_row(r"^.+: (Sistem dili|System language|Türkçe|English|العربية)$"); open_row(f"^{name}$"); time.sleep(8); find(settings, 30); time.sleep(3); alive("dil: " + name)
    tap("^Ana sayfa$"); choose("^Ayarlar$", "English", "^Settings$"); shot("dil-en"); tap("^Settings$"); time.sleep(1); shot("dil-en-ayarlar"); back()
    for tab in ("^Live$", "^Films$", "^Discover$"):
        if [n for n in nodes() if re.search(tab, n[0]) or re.search(tab, n[1])]: tap(tab); time.sleep(3); shot("dil-en-" + tab[1:-1])
    tap("^Home$"); choose("^Settings$", "العربية", "^الإعدادات$"); shot("dil-ar"); tap("^الإعدادات$"); time.sleep(1); shot("dil-ar-ayarlar"); back()
    choose("^الإعدادات$", "Türkçe", "^Ayarlar$"); print("✓ dil değişti ve Türkçeye döndü")


def reset_steps():
    """Ayarlar ilk haline döner, hesaplar kalır."""
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Tüm ayarları sıfırla$"); shot("sifirla"); tap("^Sıfırla$"); time.sleep(8)
    find("^Ayarlar$", 30); tap("^Ayarlar$"); open_row("^Hesaplar"); find("^Ev$", 10); shot("sifirlandi"); alive("ayarları sıfırlama"); print("✓ ayarlar sıfırlandı, hesap duruyor")


def player_steps():
    """Ayarlardan seçilen her oynatıcı kanalı gerçekten açar. Yedeği devreye girerse adı değişir."""
    for choice, name in (("^mpv$", "mpv"), ("^Android'in oynatıcısı$", "Android"), ("^VLC$", "VLC")):
        restart(); tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Oynatıcı: "); open_row(choice); back(); back()
        tap("^Canlı$"); tap(r"^Ulusal\s+\d"); tap("^Deneme 1")
        print("✓ oynatıcı:", player_says(rf"^(Ev|Yazlik).*  {name}$", 30)); time.sleep(3); shot("oynatici-" + name); time.sleep(12); shot("oynatici-sonra-" + name)
        # Cihazın kendi oynatıcısı bitmeyen TS yayınını sanal telefonda açamıyor. O zaman yedeğinin açtığına bakılır.
        print("  sonra:", player_says(r"(Android|ExoPlayer)$" if name == "Android" else rf"^(Ev|Yazlik).*  {name}$", 15)); alive(name)
    restart(); tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Oynatıcı: "); open_row("^Otomatik$")


def look_steps():
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Görünüm$")
    open_row("^Yuvarlak$"); open_row("^Büyük$"); shot("gorunum-degisti")
    open_row("^Uygulama simgesi"); open_row("^Hilal$"); shot("simge-secildi")
    shell("input", "keyevent", "3"); time.sleep(6)
    found = shell("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", PACKAGE)
    assert "tema_hilal" in found, "Simge değişmedi: " + found
    shot("ana-ekran")
    print("✓ simge değişti:", found.split()[-1])
    shell("monkey", "-p", PACKAGE, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(3); alive("yeni simge")
    tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Görünüm$"); open_row("^Uygulama simgesi"); tap("^Simge kendiliğinden değişsin$"); tap(r"^Otomatik \(sırayla\)$"); find("^3 saat$", 5); shot("simge-suresi")
    shell("input", "keyevent", "3"); time.sleep(6)
    found = shell("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", PACKAGE)
    assert "tema_kapadokya" in found, "Simge sıradakine geçmedi: " + found
    print("✓ simge kendiliğinden değişti:", found.split()[-1])
    shell("monkey", "-p", PACKAGE, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(3); alive("sıradaki simge")


def design_steps():
    """Her ana sayfa tasarımı ve birkaç tema açılır, resimleri çekilir."""
    def appearance(): tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Görünüm$")
    for name in ("Kapak", "Pano", "Sayfa", "Şerit"):
        appearance(); open_row("^Ana sayfa tasarımı"); open_row(f"^{name}$"); time.sleep(0.5); shot("tasarim-secim"); back(); back(); back(); time.sleep(4); shot("tasarim-" + name); alive("tasarım " + name)
        if name == "Şerit": open_row("^Yeni eklenen filmler$"); find("^Tümünü gör$", 5); shot("tasarim-serit-acik")
        print("✓ tasarım:", name)
    appearance(); open_row("^Ana sayfa tasarımı"); open_row("^Standart$"); back(); open_row("^Arka plan rengi"); open_row("^Mürdüm$"); shot("arka-plan"); back(); back(); back(); time.sleep(3); shot("tema-murdum")
    appearance(); tap("^Açık$"); time.sleep(0.5); shot("tema-acik"); tap("^Carbon"); alive("temalar"); print("✓ temalar")


def sound_steps():
    """Kartın ses düğmesi yayını yeniden başlatmaz: yeni oynatıcı kurulmaz."""
    tap("^Film$"); find("Ön izlemenin sesini", 15); time.sleep(6)
    for _ in range(3):
        adb("logcat", "-b", "main", "-c"); tap("Ön izlemenin sesini"); time.sleep(1); tap("Ön izlemenin sesini"); time.sleep(1.5)
        count = adb("logcat", "-d").decode(errors="replace").count("ExoPlayerImpl: Init")
        if count == 0: break
        # Kart tam o anda sıradakine geçmiş olabilir.
        time.sleep(4)
    assert count == 0, f"ses düğmesi yayını yeniden başlattı: {count}"
    print("✓ kartın sesi kapanıp açıldı, yayın sürdü")


def still_steps():
    """Duran görüntü gösteren kanaldan kendiliğinden çıkılır, yeniden girilince kalınır."""
    def playing(name): return sum(text == name for text, *_ in nodes()) >= 2
    def wait(name, seconds):
        end = time.time() + seconds
        while not playing(name):
            if time.time() > end: shot("duran-HATA"); raise AssertionError(f"Açık kanal {name} değil")
            time.sleep(0.5)
    tap("^Canlı$"); tap(r"^Spor  \d"); wait("Deneme Spor", 20); tap("^Deneme Duyuru$"); wait("Deneme Duyuru", 5); began = time.time(); shot("duran-goruntu")
    end = time.time() + 40
    while playing("Deneme Duyuru"):
        assert time.time() < end, "Duran görüntüden çıkılmadı"
        time.sleep(0.5)
    print(f"✓ duran görüntüden {time.time() - began:.0f} sn sonra çıkıldı"); shot("duran-sonra")
    time.sleep(4); tap("^Deneme Duyuru$"); time.sleep(20); wait("Deneme Duyuru", 1); print("✓ yeniden girilince kalındı"); alive("duran görüntü")
    tap("^Deneme Kapali"); began = time.time(); player_says("^Yazlik", 25); print(f"✓ kapalı yayın öteki hesaptan açıldı: {time.time() - began:.0f} sn"); shot("duran-oteki")


def screen_steps():
    """Canlı, Film ve Dizi'nin her tasarımı açılır, resimleri çekilir."""
    for name in ("Sahne", "Dergi", "Zaman", "Masa", "Mozaik", "Standart"):
        tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Görünüm$"); open_row("^Ekran tasarımı"); open_row(f"^{name}$"); time.sleep(0.5)
        if name == "Sahne": shot("ekran-secim")
        back(); back(); back()
        tap("^Canlı$"); find("^Deneme ", 10); time.sleep(3); shot("ekran-canli-" + name); alive("canlı " + name)
        tap("^Film$"); find("^Film \\d|^Deneme Filmi|^Bugün eklendi|^Film serileri", 10); time.sleep(3); shot("ekran-film-" + name); alive("film " + name); print("✓ ekran tasarımı:", name)


def weather_steps():
    scroll_to("^Netflix$"); time.sleep(6); shot("platformlar")
    tap("^Keşfet$"); open_row("^Hava durumu"); open_row("^Yerini yaz"); write(0, "Ankara"); time.sleep(4); shot("hava-ara")
    shell("input", "tap", *map(str, [center(n[2]) for n in nodes() if n[0] == "Ankara" and n[3] != "android.widget.EditText"][0])); time.sleep(6)
    restart(); tap("^Keşfet$"); open_row("^Hava durumu"); time.sleep(6)
    for part in range(6):
        shot(f"hava-{part + 1}"); shell("input", "swipe", "500", "1700", "500", "400", "400"); time.sleep(2)
    alive("hava"); print("✓ hava sayfası")
    open_row("^Hava radarı$"); time.sleep(8); shot("hava-radari"); alive("radar")


def widget_steps():
    # Widget'lar uygulamanın içinden ana ekrana eklenir, her biri gerçekten çizilir.
    tap("^Ayarlar$"); open_row("^Widget'lar")
    manifest = (Path(__file__).parents[1] / "app/src/main/AndroidManifest.xml").read_text()
    added = []
    for name in re.findall(r'android:name="\.widget\.\w+Widget".*?android:label="([^"]+)"', manifest):
        open_row(f"^{re.escape(name)}$")
        try: tap("(?i)^(add to home screen|add automatically|add)$", 6)
        except AssertionError: print("· eklenemedi:", name); back(); continue
        added.append(name); time.sleep(1); alive("widget " + name)
        # Ana ekran son eklenen widget'ın sayfasında açılır.
        shell("input", "keyevent", "3"); time.sleep(4); shot(f"widget-{len(added):02}")
        start(); time.sleep(1)
    time.sleep(6); alive("widget'lar")
    print("✓ widget eklendi:", len(added), added)


def backup_steps():
    # Yedek dosyası oluşturulur, hesap silinir, dosya Wi-Fi adresinden geri yüklenir.
    tap("^Ayarlar$"); open_row("^Yedekle ve geri"); open_row("^pCloud"); find("^pCloud'a bağlan$", 10); shot("pcloud"); back()
    write(0, "parola123"); write(1, "parola123")
    open_row("^Yedek dosyası oluştur$"); time.sleep(3); shot("yedek-kaydet")
    tap("^(SAVE|Save|KAYDET|Kaydet)$", 20)
    time.sleep(3); hide_keyboard()
    find("^Yedek kaydedildi", 60); shot("yedek-kaydedildi")
    path = shell("find", "/sdcard/Download", "-name", "*.olcyedek").strip().splitlines()[0]
    data = adb("exec-out", f"cat '{path}'")
    assert data[:5] == b"OLCA1" and b"gizli" not in data, "Yedek dosyası bozuk"
    print("✓ yedek oluşturuldu:", len(data), "bayt")
    back()
    scroll = lambda: shell("input", "swipe", "500", "500", "500", "1800", "200")
    for _ in range(4): scroll()
    time.sleep(1)
    open_row("^Hesaplar"); open_row("^Yazlik$"); open_row("^Hesabı sil$"); tap("^Sil$"); time.sleep(2)
    for _ in range(4): scroll()
    assert not [n for n in nodes() if n[0] == "Yazlik"], "Hesap silinmedi"
    back(); open_row("^Yedekle ve geri"); open_row("^Yedeği yükle"); open_row("^Başka telefondan"); send_backup(data)
    open_row("^Yedeğin parolası"); hide_keyboard()
    write(0, "parola123")
    # Başlık da aynı yazı, düğme onun altında.
    shell("input", "tap", *map(str, [center(n[2]) for n in nodes() if n[0] == "Yedeği yükle"][-1])); time.sleep(15)
    find("Ana sayfa|yeni içerik", 60); time.sleep(4)
    # Listeler yeniden alındığı için "yeni içerik" özeti açılabilir.
    if any(n[0] == "Kapat" for n in nodes()): tap("^Kapat$")
    tap("^Ayarlar$"); open_row("^Hesaplar"); find("^Yazlik$", 20); shot("yedek-yuklendi")
    print("✓ yedek geri yüklendi, silinen hesap döndü")
    back(); back()


def phone_backup_steps():
    # iPhone'dan gelen yedek buradakilere eklenir.
    tap("^Ayarlar$"); open_row("^Yedekle ve geri"); open_row("^Yedeği yükle"); open_row("^Başka telefondan")
    send_backup((Path(__file__).parents[1] / "app/src/test/resources/yedek.olc").read_bytes())
    find("^Yedeğin parolası", 20); shot("iphone-yedegi"); back(); back(); back()


def opening_steps():
    # Açılış sahnesi yalnızca animasyonlar açıkken görünür.
    shell("settings", "put", "global", "animator_duration_scale", "1")
    shell("am", "force-stop", PACKAGE); start(); [shot(f"acilis-{n}") for n in range(1, 6)]; time.sleep(4)
    shell("settings", "put", "global", "animator_duration_scale", "0")
    alive("açılış sahnesi"); find("Ana sayfa", 20)
    print("✓ açılış sahnesi bitti")


def add_account(name, user):
    write(0, name)
    write(1, "http://10.0.2.2:8080")
    write(2, user)
    write(3, "gizli")
    tap("^Kaydet$")


def classic_steps():
    """Klasik arayüz klasörlerle açılır, yayın klasöre girince başlar. Ana sayfaya kapalı satır eklenir, sade ana sayfa kutularla çizilir."""
    def appearance(): tap("^Ayarlar$"); open_row("^Görünüm$")
    tap("^Ana sayfa$"); appearance(); open_row("^Klasik$"); time.sleep(2); find("^Menü$", 10); shot("klasik-ana")
    tap("^Canlı$"); find(r"^\d+ kanal$", 10); time.sleep(1); shot("klasik-canli")
    assert not [n for n in nodes() if "ExoPlayer" in n[0]], "Klasörlerde yayın açıldı"
    tap("^Ulusal$"); player_says("ExoPlayer|VLC"); shot("klasik-klasor"); back(); find(r"^\d+ kanal$", 10); print("✓ klasörden geri dönüldü")
    tap("^Film$"); find("^Film geçmişi$", 10); shot("klasik-film"); tap("^Son eklenen filmler$"); time.sleep(2); shot("klasik-yeni"); back(); alive("klasik")
    tap("^Ana sayfa$"); tap("^Hesaplar$"); find("^Hesap ekle$", 5); shot("hesap-menusu"); back(); tap("^Menü$"); find("^Takvim$", 5); shot("klasik-menu"); tap("^Ayarlar$")
    open_row("^Ana sayfa$"); open_row("^Hesap durumu"); shot("ana-satirlar"); back(); open_row("^Görünüm$"); open_row("^Yeni$"); time.sleep(2)
    scroll_to("^Hesap durumu$"); time.sleep(2); shot("hesap-durumu"); tap("^Ana sayfa$"); find("^Ne izlemeli", 10); shot("basa-donus"); print("✓ sekmeye yeniden basınca sayfa başa döndü")
    restart(); tap("^Ana sayfa$"); tap("^Ayarlar$"); open_row("^Ana sayfa$"); tap("^Sade ana sayfa$"); back(); back(); time.sleep(2); shot("sade"); find("^Keşfet$", 5)
    tap("^Film$"); time.sleep(3); shot("sade-film"); tap("^Ana sayfa$"); find("^Keşfet$", 10); print("✓ sade ana sayfaya ev düğmesiyle dönüldü")
    tap("^Ayarlar$"); write(0, "baglanti"); find("^Saat ve hava durumu$", 5); shot("ayar-arama"); tap("^Saat ve hava durumu$"); open_row("^Bağlantı bilgisini göster$"); shot("baglanti-ayari"); back(); back()
    tap("^Ayarlar$"); open_row("^Ana sayfa$"); tap("^Sade ana sayfa$"); tap("^Hesap kapsülleri$"); open_row("^Son izlenen filmler$"); shot("ana-sayfa-ayari"); back(); back(); time.sleep(2); find("^Yazlik$", 10); shot("kapsuller")
    tap("^Ayarlar$"); open_row("^Ana sayfa$"); open_row("^İlk haline dön$"); back(); back(); alive("sade"); print("✓ klasik ve sade")


def steps():
    shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    tap("^Hesap ekle$", 40)
    write(1, "http://10.0.2.2:8080"); write(2, "ali"); write(3, "yanlis")
    shot("hesap-ekle")
    tap("^Kaydet$")
    find("parola yanlış")
    print("✓ yanlış parola reddedildi")
    shell("input", "keyevent", "4")
    time.sleep(1)
    tap("^Hesap ekle$")
    assert not [n for n in nodes() if n[3] == "android.widget.EditText" and "10.0.2.2" in n[0]], "Kapatılan sayfanın bilgileri duruyor"
    add_account("Ev", "ali")
    find("Yeni eklenen filmler", 40)
    tap("^Ayarlar$"); tap("^Hesaplar"); tap("^Hesap ekle$")
    add_account("Yazlik", "veli")
    find("^Yazlik$", 40)
    shot("ayarlar")
    back(); back()
    find("Yeni eklenen filmler")
    shot("ana-sayfa")
    print("✓ iki hesap eklendi")

    tap("^Canlı$")
    find("^Ulusal")
    shot("canli-liste")
    tap("^Deneme 1")
    line = player_says(r"1920x1080.*ExoPlayer|1280x720.*ExoPlayer")
    find("Deneme programı")
    shot("canli-kanal")
    print("✓ kanal açıldı:", line)
    tap("^Deneme Bozuk")
    print("✓ bozuk kanal öteki hesaptan açıldı:", player_says(r"Yazlik.*1920x1080"))
    tap("^Deneme MPEG2")
    print("✓ telefonun açamadığı yayın VLC ile açıldı:", player_says(r"Ev.*VLC", 50))
    shot("canli-vlc")
    tap("^Deneme 1")
    player_says(r"ExoPlayer")
    print("✓ VLC'den sonra kanal yeniden açıldı")
    place = None
    for attempt in range(3):
        player_says("^Tam ekran$", taps=True)
        place = next((list(map(str, center(n[2]))) for n in nodes() if n[1] == "Tam ekran"), place)
        time.sleep(1.5)
        if not any(n[0] == "Ana sayfa" for n in nodes()): break
        print("· tam ekran açılmadı, yeniden basılıyor")
        # Yavaş cihazda düğme, ekran okunurken gizlenir: yeri bilindiği için okumadan iki kez basılır.
        if place: shell("input", "tap", *place); time.sleep(0.5); shell("input", "tap", *place); time.sleep(2)
        if not any(n[0] == "Ana sayfa" for n in nodes()): break
    time.sleep(4)
    shot("tam-ekran")
    shell("input", "keyevent", "4")
    time.sleep(4)
    find("^Ulusal")
    print("✓ tam ekrana girip çıkıldı")


def film_steps():
    tap("^Film$")
    time.sleep(3); shot("filmler")
    open_row("^Bilim Kurgu$"); find("Deneme Filmi"); shot("film-tur")
    tap("Deneme Filmi"); find("üretilmiş"); shot("film-sayfasi")
    tap("^Oynat$")
    time.sleep(14)
    shot("film")
    shell("input", "keyevent", "4")
    find(r"^Devam et \(0:")
    print("✓ film oynadı, kaldığı yer saklandı:", find(r"^Devam et")[0])
    shell("input", "keyevent", "4")
    adb("logcat", "-c")
    tap("Dolby Filmi"); tap("^Oynat$")
    time.sleep(16)
    shot("film-ac3")
    # Tam ekranda oynatıcının adı yazmaz, bırakılan oynatıcı kayda geçer.
    left = [line for line in adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace").splitlines() if "Exo" in line]
    assert not left, f"AC-3 sesli film ExoPlayer'da kalmadı: {left}"
    shell("input", "keyevent", "4")
    print("✓ AC-3 sesli MKV oynadı:", find(r"^Devam et \(0:")[0])


def series_steps():
    tap("^Dizi$"); open_row("^Yerli Diziler$"); tap("^Deneme Dizisi$"); find("Bölüm 3"); shot("dizi-sayfasi")
    tap("^Bölüm 2$")
    time.sleep(14)
    shell("input", "keyevent", "4")
    print("✓ bölüm oynadı:", find("^Devam et: 1. sezon 2. bölüm")[0])


def home_steps():
    tap("^Ana sayfa$"); find("İzlemeye devam et"); shot("ana-sayfa-devam")
    tap("^Ara$"); write(0, "deneme"); find("^Filmler$"); shot("arama"); scroll_to("^Kanallar$"); scroll_to("^Deneme Spor")
    time.sleep(0.5)
    if not [n for n in nodes() if "Ana sayfa" in n[0]]: shell("input", "keyevent", "4")
    tap("^Ana sayfa$"); tap("^Keşfet$"); open_row("^Radyo$")
    time.sleep(6)
    shot("radyo")
    print("· radyo listesi:", [n[0] for n in nodes() if n[0]][:14])

    # Uygulama kapanıp açılınca listeler saklandığı yerden gelir.
    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    find("İzlemeye devam et", 20)
    print("✓ kapatıp açınca hesaplar ve kaldığı yer duruyor")


def window_steps():
    # Canlı izlerken ana ekrana dönünce küçük pencere açılır.
    tap("^Canlı$"); tap(r"^Ulusal\s+\d"); tap("^Deneme 1"); player_says("ExoPlayer")
    shell("input", "keyevent", "3"); time.sleep(4)
    shot("kucuk-pencere")
    print("· küçük pencere:", "pinned" in shell("dumpsys", "activity", "activities").lower())
    shell("am", "start", "-n", f"{PACKAGE}/.MainActivity"); time.sleep(3)
    find("^Ulusal", 20)


def card_window_steps():
    """Kartlar küçük pencerede sırayla oynar, pencere büyütülünce sayfa yerinde durur."""
    tap("^Ana sayfa$"); scroll_to("^Küçük pencerede gezsin$"); time.sleep(6); shot("kart-penceresi-once"); tap("^Küçük pencerede gezsin$"); time.sleep(6); shot("kart-penceresi")
    # Android 8 pencerenin adını yazmaz, yalnızca yığın numarasını yazar.
    assert re.search(r"pinned|Stack #4\b", shell("dumpsys", "activity", "activities"), re.I), "Kartların küçük penceresi açılmadı"
    time.sleep(30); shot("kart-penceresi-sonra"); alive("kart penceresi")
    shell("am", "start", "-n", f"{PACKAGE}/.MainActivity"); time.sleep(4); shot("kart-penceresinden-donus"); time.sleep(6); shot("kart-penceresinden-donus-sonra"); find("^Küçük pencerede gezsin$", 20); print("✓ kartlar küçük pencerede gezdi")


def wide_steps():
    # Televizyon boyu: kategoriler solda, görüntü sağda.
    shell("wm", "size", "1920x1080"); shell("wm", "density", "320"); time.sleep(5)
    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity"); time.sleep(3)
    tap("^Canlı$"); time.sleep(8)  # Son kanal kendiliğinden, yatayda tam ekran başlar.
    shot("televizyon")
    for key in ("19", "20", "20", "22"):
        shell("input", "keyevent", key)
    shot("televizyon-kumanda")
    shell("wm", "size", "reset"); shell("wm", "density", "reset")


OK, BACK, UP, DOWN, LEFT, RIGHT = "23", "4", "19", "20", "21", "22"


def press(*keys):
    for key in keys:
        shell("input", "keyevent", key)
        time.sleep(0.6)


def focused():
    """Kumandanın durduğu düğmenin bütün yazıları."""
    shell("rm", "-f", "/sdcard/ekran.xml")
    told = shell("uiautomator", "dump", "/sdcard/ekran.xml")
    text = adb("exec-out", "cat", "/sdcard/ekran.xml").decode(errors="replace")
    if not text.startswith("<?xml"): print("· ekran okunamadı:", told.strip()[:120]); return ""
    places = [node for node in ET.fromstring(text).iter("node") if node.get("focused") == "true"]
    return " | ".join(part for node in places[-1].iter("node") for part in (node.get("text"), node.get("content-desc")) if part) if places else ""


def on(pattern, wait=15):
    end = time.time() + wait
    while True:
        place = focused()
        if re.search(pattern, place): return place
        if time.time() > end: raise AssertionError(f"Kumanda burada değil: {pattern}. Durduğu yer: {place!r}")
        time.sleep(0.5)


def go(key, pattern, limit=8):
    for _ in range(limit):
        if re.search(pattern, focused()): return
        press(key)
    on(pattern, 2)


def home_fills():
    """Ana ekrana dönünce içerik gönderilir, oradaki karta basınca uygulamada o film açılır."""
    adb("logcat", "-b", "main", "-c"); restart(); find("Ne izlemeli", 20); time.sleep(6)
    press("3"); end = time.time() + 20
    while not (sent := re.findall(r"Ana ekrana gönderilen içerik: (\d+)", adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace"))):
        assert time.time() < end, "Ana ekrana içerik gönderilmedi:\n" + adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace")[-3000:]
        time.sleep(1)
    assert int(sent[-1]) > 10, f"Az içerik gönderildi: {sent}"
    time.sleep(6); shot("tv-ana-ekran")
    for _ in range(4): press(DOWN)
    time.sleep(3); shot("tv-ana-ekran-satir")
    adb("root"); time.sleep(3)
    rows = shell("content", "query", "--uri", "content://android.media.tv/preview_program", "--projection", "title:intent_uri")
    print("✓ ana ekrana gönderildi:", sent[-1], "· satırlar:", rows[:300].replace("\n", " "))
    film = re.search(r"title=(Deneme Filmi[^,]*), intent_uri=(\S+)", rows)
    if film:
        shell(f"am start '{film[2]}'"); find("Oynat|Devam et", 20); shot("tv-karttan"); print("✓ ana ekrandaki karttan film açıldı")


def refresh_keeps():
    # Basılan düğme ve kartlar yenilenirken kaybolur, kumanda menüye düşmemeli.
    restart(); on("."); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 5); go(LEFT, "Listeleri yenile", 7); press(OK); time.sleep(6); shot("tv-yenilendi")
    if any("yeni içerik eklendi" in n[0] for n in nodes()): press(BACK); time.sleep(2); shot("tv-yenilendi-2")
    place = focused()
    assert place and not re.search("^(Ana sayfa|Canlı|Film|Dizi|Radyo|Kamera|Spor)$", place), f"Yenilenince kumanda menüye düştü: {place!r}"
    print("✓ liste yenilenince kumanda sayfada kaldı:", place)


def discover_stays():
    """Üst çubuktan açılan Keşfet kendiliğinden Ana sayfa'ya dönmez."""
    bar = "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar"
    for turn in range(2):
        restart(); on("."); go(UP, bar, 5)
        # En soldaki düğmeden sola basınca menüye geçilir, bu yüzden önce sağa bakılır.
        for key in (RIGHT, LEFT):
            for _ in range(7):
                if "Keşfet" in focused(): break
                press(key)
        on("Keşfet", 2); press(OK); time.sleep(6)
        assert any("ücretsiz filmleri" in n[0] for n in nodes()), "Keşfet açık kalmadı"
        place = focused()
        assert not re.search("^(Ana sayfa|Canlı|Film|Dizi|Radyo|Kamera|Spor)$", place), f"Keşfet'te kumanda menüde: {place!r}"
    shot("tv-kesfet"); print("✓ Keşfet açık kaldı:", place)


def settings_keep():
    """Ayarların alt sayfaları açılınca kumanda menüde değil sayfada başlar."""
    restart(); on("."); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 5); go(RIGHT, "^Ayarlar", 7); press(OK); time.sleep(2)
    for name in ("^Hesaplar", "^Oynatma ve Canlı", "^Görünüm", "^Bildirimler"):
        go(DOWN, name, 25); press(OK); time.sleep(2); place = focused(); shot("tv-ayar")
        assert place and not re.search("^(Ana sayfa|Canlı|Film|Dizi|Radyo|Kamera|Spor)$", place), f"Ayar açılınca kumanda menüde: {name} {place!r}"
        print("✓ ayar sayfası:", name, "→", place); press(BACK); time.sleep(1.5); on(name)
    go(DOWN, "(saat|gün) sonra", 40); time.sleep(1); shot("tv-son-kanallar"); print("✓ son izlenen kanallar ayarı:", focused())


def cloud_code():
    """Televizyonda pCloud girişi telefona okutulan kodla yapılır."""
    restart(); on("."); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 5); go(RIGHT, "^Ayarlar", 7); press(OK); time.sleep(2)
    go(DOWN, "^Yedekle ve geri", 40); press(OK); time.sleep(2); go(DOWN, "^pCloud", 4); press(OK); find("kamerasını koda tut", 10); time.sleep(1); shot("tv-pcloud"); alive("pCloud"); print("✓ pCloud kodu göründü")


SIZES = [  # ad, piksel, yoğunluk, yazı boyu
    ("320x568", "640x1136", 320, 1.0), ("360x640", "720x1280", 320, 1.0), ("360x800", "1080x2400", 480, 1.0), ("360x800-buyuk-yazi", "1080x2400", 480, 1.3),
    ("393x852", "1080x2340", 440, 1.0), ("412x915", "1440x3200", 560, 1.0), ("448x997", "1344x2992", 480, 1.0), ("katlanan", "2076x2152", 390, 1.0),
    ("tablet", "1600x2560", 320, 1.0), ("tablet-yatay", "2560x1600", 320, 1.0)]


def size_steps():
    """Temel sayfalar bütün telefon ve tablet ekranı boylarında açılır, düğmeleri ekrana sığar."""
    start(); tap("^Hesap ekle$", 40); add_account("Ev", "ali"); find("Yeni eklenen filmler", 60)
    failed = []
    try:
        for name, size, density, font in SIZES:
            shell("am", "force-stop", PACKAGE)
            shell("wm", "size", size); shell("wm", "density", str(density)); shell("settings", "put", "system", "font_scale", str(font)); time.sleep(4)
            try:
                start(); find("^Ne izlemeli", 40); time.sleep(2); shot(f"{name}-ana")
                for button in ("^Ne izlesem", "^Takvim$", "^Kitaplık$", "^Ara$", "^Ayarlar$"): find(button, 3)
                for tab in ("Dizi", "Radyo", "Kamera", "Spor"): tap(f"^{tab}$", 5); time.sleep(1.5); shot(f"{name}-{tab.lower()}")
                tap("^Film$", 5); time.sleep(1.5); shot(f"{name}-film"); open_row("^Film \\d+"); find("^(Oynat|Devam et)", 10); shot(f"{name}-film-sayfasi"); back()
                tap("^Ana sayfa$", 5); tap("^Ayarlar$"); time.sleep(1); shot(f"{name}-ayarlar"); open_row("^Görünüm$"); shot(f"{name}-gorunum"); back(); back()
                tap("^Canlı$", 5); player_says("ExoPlayer|VLC"); shot(f"{name}-canli")
                alive(name); print("✓ ekran boyu:", name, flush=True)
            except (AssertionError, IndexError, OSError) as error:
                failed.append(name); shot(f"HATA-{name}"); print("HATA:", name, repr(error)[:1200], flush=True); adb("logcat", "-b", "crash", "-c")
    finally: shell("wm", "size", "reset"); shell("wm", "density", "reset"); shell("settings", "put", "system", "font_scale", "1.0")
    assert not failed, f"Geçmeyen ekran boyları: {failed}"


def paces_open():
    """Geçiş süresi, uyku zamanlayıcısı ve silme süresi kumandayla seçilir, pencere kapanınca kumanda düğmede kalır."""
    restart(); on("."); press(LEFT); go(DOWN, "^Film"); find("Filmlerde ne var", 15); time.sleep(2); press(RIGHT); time.sleep(1); shot("tv-film-kartlari")
    go(UP, "^(Karışık|Geçiş süresi)", 4); go(RIGHT, "^Geçiş süresi", 2); print("· film geçişi:", focused()); press(OK); on(re.escape("Otomatik (rastgele)")); shot("tv-gecis-suresi"); go(DOWN, "^5 saniye"); press(OK)
    print("✓ geçiş süresi seçildi:", on("Geçiş süresi: 5 saniye"))
    press(DOWN); first = on("."); time.sleep(25); second = focused(); shot("tv-gecis-sonrasi")
    assert first != second, f"Kart kendiliğinden geçmedi: {first!r}"
    print("✓ kart geçti:", first, "→", second)
    go(LEFT, "^(Ana sayfa|Film)$", 25); go(DOWN, "^Radyo"); time.sleep(3); press(RIGHT); time.sleep(1); go(LEFT, "^Uyku", 5); press(OK)
    on("Kapalı"); press(DOWN); on("^15 dakika"); shot("tv-uyku"); press(OK); print("✓ uyku zamanlayıcısı:", on(r"Uyku zamanlayıcısı: \d\d:\d\d")); shot("tv-radyo-dugmeler")
    find("^Ekranı karart$", 20); go(RIGHT, "^Ekranı karart$", 4); press(OK); find("^Karartılmış ekran$", 8); shot("tv-karartma"); time.sleep(4)
    assert "state=3" in shell("dumpsys", "media_session") or "PLAYING" in shell("dumpsys", "media_session"), "Ekran kararınca radyo durdu"
    press(DOWN); print("✓ ekran karartma, bir tuşla döndü:", on("^Ekranı karart$"))


def pick_design(name, names):
    """Izgaradaki tasarıma satır satır gider."""
    any_name = "(^|\\W)(" + "|".join(names) + ")"
    go(DOWN, any_name, 6)
    for _ in range(3):
        steps = 0
        while True:
            before = focused()
            if re.search(f"(^|\\W){name}", before): return
            press(RIGHT)
            if focused() == before: break
            steps += 1
        # Satır başına dönülür, fazladan sola basılırsa menüye çıkılır.
        press(*[LEFT] * steps, DOWN)
    raise AssertionError(f"tasarım seçilemedi: {name}, kumanda: {focused()}")


def designs_open():
    """Televizyonda her tasarım kumandayla seçilir ve ana sayfada kumanda bir karta gelir."""
    for name in ("Kapak", "Pano", "Sayfa", "Şerit", "Standart"):
        restart(); on("."); time.sleep(1); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 25); go(RIGHT, "^Ayarlar", 7); press(OK); time.sleep(2)
        go(DOWN, "^Görünüm", 40); press(OK); time.sleep(1.5); go(DOWN, "Ana sayfa tasarımı", 30); press(OK); time.sleep(1.5)
        pick_design(name, ("Standart", "Kapak", "Pano", "Sayfa", "Şerit"))
        press(OK); time.sleep(0.5); shot("tv-tasarim-secim"); restart(); time.sleep(4); print("✓ tasarım:", name, "→", on(".")); shot("tv-tasarim-" + name)
        press(DOWN, DOWN); time.sleep(1); shot("tv-tasarim-" + name); alive("tasarım " + name)


def screens_open():
    """Televizyonda her ekran tasarımında kumanda listeye girer ve kanal açılır."""
    for name in ("Sahne", "Dergi", "Zaman", "Masa", "Mozaik", "Standart"):
        restart(); on("."); time.sleep(1); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 25); go(RIGHT, "^Ayarlar", 7); press(OK); time.sleep(2)
        go(DOWN, "^Görünüm", 40); press(OK); time.sleep(1.5); go(DOWN, "Ekran tasarımı", 30); press(OK); time.sleep(1.5)
        pick_design(name, ("Standart", "Sahne", "Dergi", "Zaman", "Masa", "Mozaik"))
        assert re.search(f"(^|\\W){name}", focused()), f"tasarım seçilemedi: {name}, kumanda: {focused()}"
        press(OK); restart(); on("."); go(LEFT, "^Ana sayfa", 8); go(DOWN, "^Canlı"); press(OK); time.sleep(4)
        print("✓ ekran tasarımı:", name, "→", on(".")); shot("tv-ekran-canli-" + name); press(DOWN, DOWN); shot("tv-ekran-canli2-" + name); alive("canlı " + name)
        go(LEFT, "^Canlı", 8); go(DOWN, "^Film"); time.sleep(1); press(OK); time.sleep(3); print("  film:", on(".")); shot("tv-ekran-film-" + name); press(DOWN, DOWN); time.sleep(1); shot("tv-ekran-film2-" + name); alive("film " + name)


def sports_open():
    """Televizyonda Spor sayfasında kumanda kartlarda gezer ve maç sayfası açılır."""
    restart(); on("."); go(LEFT, "^Ana sayfa", 8); go(DOWN, "^Spor", 10); press(OK); time.sleep(3); print("✓ Spor ilk yerden başladı:", on("Favori takımını seç|Takım ekle|VS|[0-9]{2}:[0-9]{2}", 8)[:60]); time.sleep(17); shot("tv-spor-1")
    for turn in range(2, 6): press(DOWN, DOWN); time.sleep(1.5); print("  spor:", focused()[:80]); shot(f"tv-spor-{turn}")
    alive("spor")
    go(UP, "VS|CANLI|hafta|[0-9]{2}:[0-9]{2}", 14); press(OK); time.sleep(6); find("Kanallar", 10); shot("tv-mac")
    channel = "(beIN Sports 1|A Spor|S Sport|TRT Spor)"
    go(DOWN, channel, 12); print("  maçın kanalı:", focused()[:60]); press(OK); print("✓ maçtan kanal açıldı:", find("1280x720", 40)[0]); shot("tv-mac-kanal")
    back(); find("Eşleşen yayıncılar|Olası kanallar|Maçı gösteren", 10); print("✓ geri tuşu maça döndü:", focused()[:60]); shot("tv-mac-2"); alive("maç")
    print("✓ spor sayfası")


def new_arrives():
    """Açılınca yeni eklenen film beklenmeden görünür, kart ve radyo kendiliğinden oynar."""
    import urllib.request
    urllib.request.urlopen("http://localhost:8080/yeni").read()
    # Yeni açılışta liste 15 dakikadan eskiyse kendiliğinden yenilenir, burada beklememek için düğmeye basılır.
    restart(); on("."); go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 5); go(LEFT, "Listeleri yenile", 7); press(OK)
    began = time.time(); find("yeni içerik eklendi", 40); find("Yepyeni Film", 5)
    print(f"✓ yeni film yenilemeden {time.time() - began:.0f} sn sonra ekranda"); shot("tv-yeni-film")
    place = focused(); press(DOWN); assert focused() != place, "Bildirim tuşu yuttu"; print("✓ bildirim kumandayı almadı")
    press(UP); on(re.escape(place)); time.sleep(8); shot("tv-on-izleme"); time.sleep(14); shot("tv-on-izleme-2")
    assert "SurfaceView" in "".join(l for l in shell("dumpsys", "SurfaceFlinger", "--list").splitlines() if PACKAGE in l), "Kart oynamadı"
    print("✓ kart kendiliğinden oynadı, kumanda:", focused())
    go(LEFT, "^Ana sayfa", 25); go(DOWN, "^Radyo"); time.sleep(12); shot("tv-radyo")
    state = re.search(r"state=PlaybackState \{state=(\w+)", shell("dumpsys", "media_session"))
    print("· radyo:", state and state[1])
    press(UP); time.sleep(4); shot("tv-radyo-sonrasi")


def saver_shows():
    """Ekran koruyucu kendi işleminde açılır ve internetten resim gösterir."""
    adb("logcat", "-b", "main", "-c")
    for key, value in (("screensaver_enabled", "1"), ("screensaver_components", f"{PACKAGE}/.ui." + ("LightScreensaver" if int(shell("getprop", "ro.build.version.sdk")) < 29 else "Screensaver"))): shell("settings", "put", "secure", key, value)
    shell("am", "start", "-n", "com.android.systemui/.Somnambulator"); end = time.time() + 60
    while "Ekran koruyucu:" not in (log := adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace")):
        if time.time() > end: shot("HATA-koruyucu"); raise AssertionError("Ekran koruyucu resim göstermedi:\n" + log[-2000:])
        time.sleep(2)
    time.sleep(4); shot("tv-koruyucu"); time.sleep(22); shot("tv-koruyucu-2")
    print("✓ ekran koruyucu:", re.findall(r"Ekran koruyucu: .*", log)[-1], "·", shell("dumpsys", "meminfo", PACKAGE + ":koruyucu").split("TOTAL")[1][:40].strip() if "TOTAL" in shell("dumpsys", "meminfo", PACKAGE + ":koruyucu") else "")
    press("4")


def idle_shows():
    """Uygulama açıkken boşta kalınınca resimler çıkar, tuş yalnızca onu kapatır."""
    shell("settings", "put", "global", "olcstream_bosta", "15"); adb("logcat", "-b", "main", "-c"); restart(); on("."); press(OK); find("Oynat|Devam et", 15); press(BACK); place = on(".")
    time.sleep(32); shot("tv-bosta")
    shell("settings", "delete", "global", "olcstream_bosta")
    log = adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace")
    assert "Boşta ekran koruyucusu açıldı" in log, "Boşta ekran koruyucu açılmadı"
    press(OK); time.sleep(3); shot("tv-bosta-sonrasi")
    assert focused() == place or re.search("^(Film|.*Dizi)", focused() or ""), f"Tuş sayfaya geçti: {focused()!r}"
    print("✓ boşta kalınca ekran koruyucu çıktı, tuşla kapandı:", focused())


def phone_sends():
    """iPhone'daki "Televizyona gönder"in yaptığını yapar: duyurulan alıcıya bağlanıp yayın açtırır."""
    import json, socket, ssl, struct
    # Önceki açılışların kapanmış kapıları kayıtta kalmasın.
    adb("logcat", "-b", "main", "-c"); restart()
    end = time.time() + 40
    while not (ports := re.findall(r"Alıcı hazır: (\d+)", adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace"))):
        assert time.time() < end, "Televizyon kendini ağda duyurmadı"
        time.sleep(2)
    adb("forward", "tcp:9009", "tcp:" + ports[-1]); adb("reverse", "tcp:8081", "tcp:8080")
    trust = ssl.create_default_context(); trust.check_hostname = False; trust.verify_mode = ssl.CERT_NONE
    try: secure = trust.wrap_socket(socket.create_connection(("127.0.0.1", 9009), 15))
    except OSError as error: raise AssertionError(f"Alıcıya bağlanılamadı: {error!r}\n" + adb("logcat", "-d", "-s", "OlcStream").decode(errors="replace")[-5000:])
    with secure as phone:
        def field(number, text): return bytes([number << 3 | 2]) + (bytes([len(text) & 127 | 128, len(text) >> 7]) if len(text) > 127 else bytes([len(text)])) + text
        def read(size):
            data = b""
            while len(data) < size:
                part = phone.recv(size - len(data)); assert part, "Televizyon bağlantıyı kesti"; data += part
            return data
        def ask(space, to, **message):
            data = b"\x08\0" + field(2, b"sender-1") + field(3, to) + field(4, b"urn:x-cast:com.google.cast." + space) + b"\x28\0" + field(6, json.dumps(message).encode())
            phone.sendall(struct.pack(">I", len(data)) + data)
            return read(struct.unpack(">I", read(4))[0]).decode(errors="replace")
        assert "CC1AD845" in ask(b"receiver", b"receiver-0", type="LAUNCH", appId="CC1AD845", requestId=1)
        answer = ask(b"media", b"olcstream-1", type="LOAD", requestId=2, media={"contentId": "http://127.0.0.1:8081/live/ali/gizli/1.ts", "streamType": "LIVE", "metadata": {"title": "Telefondan gelen"}})
        end = time.time() + 30
        while "PLAYING" not in answer:
            assert time.time() < end, "Telefonun gönderdiği yayın açılmadı: " + answer[-300:]
            time.sleep(1); answer = ask(b"media", b"olcstream-1", type="GET_STATUS", requestId=3)
        time.sleep(3); shot("tv-telefondan")
    print("✓ telefondan gönderilen yayın açıldı")


def tv_account():
    """Dokunmadan, yalnızca kumandanın tuşlarıyla."""
    shell("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    on("Hesap ekle", 40); shot("tv-bos"); press(OK)
    on("Xtream")
    press(DOWN); hide_keyboard()
    for text in ("Ev", "http://10.0.2.2:8080", "ali", "gizli"):
        shell("input", "text", text); time.sleep(0.5); hide_keyboard()
        if text == "ali": shot("tv-hesap")
        press(DOWN); hide_keyboard()
    go(DOWN, "Kaydet", 2); press(OK)
    find("Ne izlemeli", 40)
    print("✓ kumandayla hesap eklendi, kumanda:", on("Film", 60))


def tv_parts(*parts):
    """Biri kalsa da ötekiler denenir."""
    failed = []
    only = os.environ.get("BOLUMLER", "").split()
    for part in parts:
        if only and part.__name__ not in only: continue
        try: part()
        except (AssertionError, IndexError, OSError) as error:
            failed.append(part.__name__); shot("HATA-" + part.__name__); print("HATA:", part.__name__, repr(error)[:1500])
    assert not failed, f"Geçmeyen bölümler: {failed}"


def simple_on_tv():
    """Sade ana sayfada menü durmaz, kutudan girilen bölümden geri tuşuyla dönülür."""
    # Dokunulmaz: dokununca cihaz kumanda odağını kaldırır, sonraki bölümler de odaksız kalır.
    def switch():
        go(UP, "Listeleri yenile|Ne izlesem|Keşfet|Takvim|Kitaplık|^Hesaplar$|^Ara$|^Ayarlar", 25); go(RIGHT, "^Ayarlar", 8); press(OK); time.sleep(2)
        go(DOWN, "^Ana sayfa", 40); press(OK); time.sleep(1.5); go(DOWN, "^Sade ana sayfa", 30); press(OK); time.sleep(1); press(BACK); time.sleep(1); press(BACK); time.sleep(2)
    restart(); on("."); switch(); shot("tv-sade")
    try:
        restart(); on("."); shot("tv-sade-acilis"); go(DOWN, "^(Canlı|Film|Dizi|Spor|Radyo|Keşfet)$", 6); go(UP, "^(Canlı|Film|Dizi)$", 3); go(RIGHT, "^Film$", 3); press(OK); time.sleep(4); shot("tv-sade-film")
        on("."); print("  sade filmde kumanda:", focused()[:60]); press(BACK); find("^Keşfet$", 10); on("."); print("✓ sade ana sayfaya geri tuşuyla dönüldü:", focused()[:60])
    finally: restart(); on("."); switch()
    alive("sade")


def tv_speaks():
    """Televizyon İngilizceyken uygulama da İngilizce açılır."""
    shell("settings", "put", "global", "olcstream_dil", "en"); restart()
    try: find("^Settings$", 30); time.sleep(4); shot("tv-dil-en"); alive("İngilizce"); print("✓ İngilizce açıldı")
    finally: shell("settings", "put", "global", "olcstream_dil", "tr"); restart()


def open_options():
    """Görüntünün seçenekleri. Yavaş cihazda düğmeler bu arada kapanırsa yeniden açılır."""
    for turn in range(3):
        try: press(UP); go(RIGHT, "Seçenekler", 4); press(OK); on("Altyazı: Kapalı", 8); return
        except AssertionError as error:
            if turn == 2: raise
            print("· düğmeler kapandı, yeniden açılıyor:", error); time.sleep(8); press(OK); on("Duraklat")


def tv_steps():
    tv_account()
    shot("tv-ana-sayfa")
    tv_parts(tv_live, tv_films, tv_again, discover_stays, settings_keep, cloud_code, simple_on_tv, paces_open, designs_open, sports_open, screens_open, new_arrives, idle_shows, phone_sends, home_fills, tv_speaks, saver_shows)


def tv_live():
    """Kumandayla kanal, tam ekran, sonraki kanal ve görüntünün düğmeleri."""
    # Kartlar kendiliğinden ilerlemiş olabilir, menüye varana kadar sola gidilir.
    go(LEFT, "^(Ana sayfa|Canlı)", 4); go(DOWN, "^Canlı"); press(OK)
    on("Deneme 1"); press(OK); time.sleep(6)
    shot("tv-canli")
    press(OK); time.sleep(3); shot("tv-tam-ekran")
    press(OK); on("Duraklat")
    print("✓ kanal tam ekran:", find("1280x720.*ExoPlayer")[0])
    # Düğmeler 8 saniyede kendiliğinden kapanır. Kapanınca açılıp geri tuşuyla kapatılır, tam ekranda kalınmalı.
    time.sleep(9); press(OK, BACK, DOWN); time.sleep(8); shot("tv-sonraki")
    press(OK)
    print("✓ aşağı oku sonraki kanala geçti:", find("Ev.*VLC", 30)[0])
    on("Duraklat"); press(RIGHT); on("Sonraki kanal"); shot("tv-dugmeler")
    open_options(); go(DOWN, r"^Kapalı$|^\d+ dk", 9); press(UP); go(LEFT, "^Otomatik$", 6); shot("tv-secenekler")
    press(BACK); time.sleep(9)
    press(BACK)
    print("✓ geri tuşuyla listeye dönüldü, kumanda:", on("Deneme MPEG2"))
    press(LEFT); go(DOWN, "^Film"); find("Kanallarda oynayan filmler", 15); time.sleep(1); shot("tv-menu"); on("^Film")
    print("✓ üstüne gelinen sekme tıklanmadan açıldı, kumanda menüde kaldı")


def tv_films():
    restart(); on("."); go(LEFT, "^Ana sayfa", 4); go(DOWN, "^Film"); find("Kanallarda oynayan filmler", 15); press(OK)
    time.sleep(2); shot("tv-filmler"); go(DOWN, "Bilim Kurgu", 8); press(OK)
    first = on("Film"); press(RIGHT); second = focused()
    assert first != second, "Sağ ok öteki filme geçmedi"
    press(LEFT); on(re.escape(first)); shot("tv-film-tur"); press(OK)
    on("Oynat"); shot("tv-film-sayfasi"); press(OK); time.sleep(12)
    press(RIGHT); shot("tv-film"); press(BACK)
    on("Devam et|Oynat"); print("✓ film oynadı ve sayfasına dönüldü")
    press(BACK); on(re.escape(first)); press(BACK); on("Bilim Kurgu")
    print("✓ geri dönünce kumanda kaldığı yerde")


def tv_again():
    restart(); on("."); go(DOWN, "^(Netflix|Disney|BluTV|Exxen)", 6); go(LEFT, "^Netflix"); time.sleep(5); shot("tv-platformlar"); press(OK); find("Netflix Dizisi"); shot("tv-netflix")
    print("✓ platformlar")
    refresh_keeps()
    # Yeniden açılış: ad televizyonun üstünde durur, ana sayfa listeleri beklemez.
    shell("settings", "put", "global", "animator_duration_scale", "1")
    shell("am", "force-stop", PACKAGE); start()
    for part in range(4): shot(f"tv-acilis-{part + 1}"); time.sleep(0.3)
    shell("settings", "put", "global", "animator_duration_scale", "0")
    find("Ne izlemeli", 10); shot("tv-yeniden"); alive("yeniden açılış"); print("✓ yeniden açıldı")


adb("install", "-r", sys.argv[1])
# Sanal cihazlar İngilizcedir, uygulama Türkçe denenir.
shell("settings", "put", "global", "olcstream_dil", "tr")
adb("logcat", "-c")
# Sanal telefonun kendi pencereleri (tam ekran açıklaması, yanıt vermeyen ana ekran) denemenin önüne geçmesin.
shell("settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
shell("settings", "put", "global", "hide_error_dialogs", "1")
try:
    if "boylar" in sys.argv[3:]: size_steps()
    elif "tv" in sys.argv[3:]:
        if os.environ.get("YALNIZ_GONDERME"):
            tv_account()
            tv_parts(screens_open, designs_open, paces_open, refresh_keeps, settings_keep, new_arrives, idle_shows, phone_sends, home_fills, saver_shows)
        else: tv_steps()
    else:
        steps()
        # Bölümler birbirine bağlı değildir: biri kalsa da ötekiler denenir.
        failed = []
        only = [name for name in os.environ.get("BOLUMLER", "").split() if name]
        for part in (film_steps, series_steps, home_steps, window_steps, card_window_steps, settings_steps, discover_steps, live_steps, sound_steps, still_steps, screen_steps, *((saver_shows,) if int(shell("getprop", "ro.build.version.sdk")) < 29 else ()), player_steps, design_steps, classic_steps, look_steps, profile_steps, name_steps, guide_steps, weather_steps, widget_steps, backup_steps, phone_backup_steps, opening_steps, wide_steps, language_steps, reset_steps):
            if only and part.__name__ not in only: continue
            restart()
            try: part()
            except (AssertionError, IndexError, OSError) as error:
                failed.append(part.__name__); shot("HATA-" + part.__name__)
                print("HATA:", part.__name__, repr(error)[:3000])
                print(adb("logcat", "-d", "-b", "crash").decode(errors="replace")[-4000:])
                adb("logcat", "-b", "crash", "-c")
        assert not failed, f"Geçmeyen bölümler: {failed}"
    log = adb("logcat", "-d", "-b", "crash").decode(errors="replace")
    assert PACKAGE not in log, "Uygulama kapandı:\n" + log
    frozen = [line for line in adb("logcat", "-d", "*:E").decode(errors="replace").splitlines() if "ANR in " + PACKAGE in line]
    assert not frozen, f"Uygulama dondu: {frozen}"
    print("Hepsi geçti")
except AssertionError as error:
    shot("HATA")
    print("HATA:", error)
    print(adb("logcat", "-d", "-b", "crash").decode(errors="replace")[-6000:])
    print("\n".join(adb("logcat", "-d", "*:W").decode(errors="replace").splitlines()[-60:]))
    sys.exit(1)

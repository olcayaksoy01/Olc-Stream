package com.olcayaksoy01.olcstream.core

import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Ekran koruyucudaki tek resim. `credit`: çekenin adı ve lisans, resmin altında yazar. */
@Serializable
data class Scene(val address: String, val title: String, val credit: String, val width: Int, val height: Int) {
    /** Ekranı kesilmeden doldurmaya yakın. */
    val isWide get() = width * 10 >= height * 14
}

/** Resimlerin geldiği yerler. Hepsi ücretsizdir; `keyPage` olanlar kullanıcının kendi üyeliğinden aldığı anahtarı ister. */
enum class ScenerySource(val title: String, val keyPage: String? = null) {
    Landscapes(tr("Dünyadan manzaralar")), Turkey(tr("Türkiye")), Cities(tr("Şehirler")), Animals(tr("Hayvanlar")), Birds(tr("Kuşlar")), Flowers(tr("Çiçekler")), Underwater(tr("Deniz altı")),
    Bing(tr("Bing günün resimleri")), Picsum(tr("Unsplash seçmeleri")), Space(tr("Uzay (NASA)")), Paintings(tr("Cleveland Müzesi tabloları")), Chicago(tr("Chicago Sanat Enstitüsü tabloları")),
    Unsplash(tr("Unsplash, her gün yeni"), "unsplash.com/oauth/applications"), Pexels("Pexels", "pexels.com/api/key"), Pixabay("Pixabay", "pixabay.com/api/docs");

    /** O günün resimleri. Gün değişince başka resimler gelir. */
    suspend fun scenes(fetcher: Fetcher, day: Long, key: String = ""): List<Scene> {
        if (keyPage != null && key.isEmpty()) return emptyList()
        val random = Random(day * 31 + ordinal)
        return when (this) {
            Landscapes -> commons(fetcher, "Featured pictures of landscapes", random)
            Turkey -> search(fetcher, "Turkey", random)
            Cities -> search(fetcher, "cityscape", random)
            Animals -> search(fetcher, "mammal", random)
            Underwater -> search(fetcher, "underwater", random)
            Bing -> bing(fetcher.jsonObject(address("$BING/HPImageArchive.aspx", "format" to "js", "idx" to 0, "n" to 8, "mkt" to "tr-TR")))
            Picsum -> picsum(fetcher.json(address("https://picsum.photos/v2/list", "page" to 1 + random.nextInt(9), "limit" to 100)))
            Chicago -> chicago(fetcher.jsonObject(address("https://api.artic.edu/api/v1/artworks/search", "q" to "landscape painting", "query[term][is_public_domain]" to "true", "limit" to 60, "page" to 1 + random.nextInt(8), "fields" to "title,image_id,artist_title,thumbnail")))
            Unsplash -> unsplash(fetcher.json(address("https://api.unsplash.com/photos/random", "count" to 30, "orientation" to "landscape", "query" to "nature landscape"), mapOf("Authorization" to "Client-ID $key")))
            Pexels -> pexels(fetcher.jsonObject(address("https://api.pexels.com/v1/search", "query" to "landscape", "orientation" to "landscape", "per_page" to 60, "page" to 1 + random.nextInt(20)), mapOf("Authorization" to key)))
            Pixabay -> pixabay(fetcher.jsonObject(address("https://pixabay.com/api/", "key" to key, "image_type" to "photo", "orientation" to "horizontal", "category" to "nature", "editors_choice" to "true", "safesearch" to "true", "per_page" to 60, "page" to 1 + random.nextInt(4))))
            Flowers -> commons(fetcher, "Featured pictures of flowers", random)
            Birds -> commons(fetcher, "Featured pictures of birds", random)
            Space -> space(fetcher.jsonObject(address("https://images-api.nasa.gov/search", "q" to SKIES[random.nextInt(SKIES.size)], "media_type" to "image", "page_size" to 100)))
            Paintings -> paintings(fetcher.jsonObject(address("https://openaccess-api.clevelandart.org/api/artworks/", "cc0" to 1, "has_image" to 1, "type" to "Painting", "q" to "landscape", "limit" to 60, "skip" to random.nextInt(8) * 50, "fields" to "title,creators,images")))
        }.shuffled(random).take(EACH)
    }

    /** Önce yalnızca adlar, sonra seçilenlerin bilgileri istenir: günde iki küçük sorgu. */
    private suspend fun commons(fetcher: Fetcher, category: String, random: Random): List<Scene> {
        val headers = mapOf("User-Agent" to "${Http.USER_AGENT} (Android)")
        val names = fetcher.jsonObject(address(COMMONS, "action" to "query", "format" to "json", "list" to "categorymembers", "cmtype" to "file", "cmlimit" to 500, "cmtitle" to "Category:$category"), headers)
            .child("query")?.get("categorymembers").objects().mapNotNull { it.text("title") }
        return details(fetcher, names, headers, random)
    }

    private suspend fun details(fetcher: Fetcher, names: List<String>, headers: Map<String, String>, random: Random): List<Scene> {
        if (names.isEmpty()) return emptyList()
        return photos(fetcher.jsonObject(address(COMMONS, "action" to "query", "format" to "json", "prop" to "imageinfo", "iiprop" to "url|size|extmetadata", "iiurlwidth" to 1920,
            "iiextmetadatafilter" to "Artist|LicenseShortName", "titles" to names.shuffled(random).take(40).joinToString("|")), headers))
    }

    /** Konusu seçilmiş resimler içinde aranır. */
    private suspend fun search(fetcher: Fetcher, subject: String, random: Random): List<Scene> {
        val headers = mapOf("User-Agent" to "${Http.USER_AGENT} (Android)")
        val names = fetcher.jsonObject(address(COMMONS, "action" to "query", "format" to "json", "list" to "search", "srnamespace" to 6, "srlimit" to 300, "srinfo" to "", "srprop" to "", "srsearch" to "incategory:\"Featured pictures on Wikimedia Commons\" $subject"), headers)
            .child("query")?.get("search").objects().mapNotNull { it.text("title") }
        return details(fetcher, names, headers, random)
    }

    companion object {
        private const val EACH = 12
        private const val BING = "https://www.bing.com"
        private const val COMMONS = "https://commons.wikimedia.org/w/api.php"
        private val SKIES = listOf("nebula", "spiral galaxy", "star cluster", "earth from space station", "saturn cassini", "jupiter juno", "hubble galaxy", "webb telescope nebula", "aurora space station", "mars landscape")

        internal fun photos(root: JsonObject) = root.child("query")?.child("pages")?.values.orEmpty().mapNotNull { page ->
            val record = page as? JsonObject ?: return@mapNotNull null
            val info = record["imageinfo"].objects().firstOrNull() ?: return@mapNotNull null
            val about = info.child("extmetadata")
            scene(info.text("thumburl") ?: return@mapNotNull null, record.text("title").orEmpty().removePrefix("File:").substringBeforeLast('.').replace('_', ' '),
                listOfNotNull(about?.child("Artist")?.text("value")?.plain(), about?.child("LicenseShortName")?.text("value"), "Wikimedia Commons").joinToString(" · "), info.integer("width"), info.integer("height"), 1600)
        }

        internal fun space(root: JsonObject) = root.child("collection")?.get("items").objects().mapNotNull { item ->
            // Özgün dosya onlarca megabayt olabilir, televizyona yetenlerin en büyüğü alınır.
            val link = item["links"].objects().filter { it.text("render") == "image" && (it.integer("width") ?: 0) in 1200..2600 }.maxByOrNull { it.integer("width") ?: 0 } ?: return@mapNotNull null
            scene(link.text("href") ?: return@mapNotNull null, item["data"].objects().firstOrNull()?.text("title").orEmpty(), "NASA", link.integer("width"), link.integer("height"), 1200)
        }

        internal fun paintings(root: JsonObject) = root["data"].objects().mapNotNull { work ->
            val picture = work.child("images")?.child("print") ?: return@mapNotNull null
            scene(picture.text("url") ?: return@mapNotNull null, work.text("title").orEmpty(),
                listOfNotNull(work["creators"].objects().firstOrNull()?.text("description")?.substringBefore(" ("), "Cleveland Museum of Art").joinToString(" · "), picture.integer("width"), picture.integer("height"), 1200)
        }

        internal fun bing(root: JsonObject) = root["images"].objects().mapNotNull { image ->
            val about = image.text("copyright").orEmpty()
            scene(BING + (image.text("urlbase") ?: return@mapNotNull null) + "_1920x1080.jpg", about.substringBefore(" (©"), listOfNotNull(about.substringAfter("(", "").trimEnd(')').ifEmpty { null }, "Bing").joinToString(" · "), 1920, 1080, 1200)
        }

        internal fun picsum(root: JsonElement?) = root.objects().mapNotNull { photo ->
            scene("https://picsum.photos/id/${photo.text("id") ?: return@mapNotNull null}/1920/1080", "", listOfNotNull(photo.text("author"), "Unsplash").joinToString(" · "), photo.integer("width"), photo.integer("height"), 1600)
        }

        internal fun chicago(root: JsonObject) = root["data"].objects().mapNotNull { work ->
            val size = work.child("thumbnail")
            scene("https://www.artic.edu/iiif/2/${work.text("image_id") ?: return@mapNotNull null}/full/1686,/0/default.jpg", work.text("title").orEmpty(), listOfNotNull(work.text("artist_title"), "Art Institute of Chicago").joinToString(" · "), size?.integer("width"), size?.integer("height"), 1686)
        }

        internal fun unsplash(root: JsonElement?) = root.objects().mapNotNull { photo ->
            val address = photo.child("urls")?.text("raw") ?: return@mapNotNull null
            scene(address + (if ('?' in address) "&" else "?") + "w=1920&q=80&fm=jpg&fit=max", photo.text("description").orEmpty(), listOfNotNull(photo.child("user")?.text("name"), "Unsplash").joinToString(" · "), photo.integer("width"), photo.integer("height"), 1600)
        }

        internal fun pexels(root: JsonObject) = root["photos"].objects().mapNotNull { photo ->
            scene((photo.child("src")?.text("original") ?: return@mapNotNull null) + "?auto=compress&cs=tinysrgb&w=1920", photo.text("alt").orEmpty(), listOfNotNull(photo.text("photographer"), "Pexels").joinToString(" · "), photo.integer("width"), photo.integer("height"), 1600)
        }

        internal fun pixabay(root: JsonObject) = root["hits"].objects().mapNotNull { photo ->
            scene(photo.text("largeImageURL") ?: return@mapNotNull null, "", listOfNotNull(photo.text("user"), "Pixabay").joinToString(" · "), photo.integer("imageWidth"), photo.integer("imageHeight"), 1600)
        }

        private fun scene(address: String, title: String, credit: String, width: Long?, height: Long?, least: Int): Scene? {
            if (width == null || height == null || width < least || height <= 0) return null
            return Scene(address.replace("http://", "https://"), title.trim().take(90), credit, width.toInt(), height.toInt()).takeIf { it.isWide && width < height * 3 }
        }

        private fun String.plain() = replace(Regex("<[^>]*>"), " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty { null }
    }
}


package com.ozzkkk.mp3topluindirici.ui.feature

/**
 * LazyColumn öğe anahtarları.
 *
 * YouTube oynatma listelerinde aynı video birden fazla kez yer alabilir. Anahtar olarak yalnızca
 * `videoId` kullanılırsa Compose şu hatayla çöker:
 * `IllegalArgumentException: Key "..." was already used. If you are using LazyColumn/Row please
 * make sure you provide a unique key for each item.`
 * Bu çöküş, tekrar eden öğe kaydırma sırasında kompozisyona girdiği anda oluşur (uzun listelerde
 * listenin sonuna doğru kaydırırken görülür). İndeks eklenerek anahtar her zaman benzersiz olur.
 */
object PlaylistRowKeys {

    fun trackKey(index: Int, videoId: String): String = "track:$index:$videoId"

    fun draftKey(index: Int, url: String): String = "draft:$index:$url"
}

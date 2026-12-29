package com.example.core.util

import com.example.core.model.InvoiceDto
import com.example.core.model.ProductDto
import com.example.core.model.PurchaseDto
import com.example.core.model.SaleDto
import com.example.core.model.StockEntryVoucherDto
import com.example.core.model.StockMovementDto
import org.json.JSONArray
import org.json.JSONObject

data class ProductCategoryOption(
    val key: String,
    val labelEn: String,
    val labelBn: String
) {
    fun label(lang: String): String = if (lang == "bn") labelBn else labelEn
}

data class BrandCatalogEntry(
    val company: String,
    val categories: List<String>,
    val modelsByCategory: Map<String, List<String>>
) {
    fun allModels(): List<String> = modelsByCategory.values.flatten().distinct()

    fun modelsFor(categoryKey: String): List<String> {
        if (categoryKey.isBlank() || categoryKey == "All" || categoryKey == "Other") return allModels()
        return modelsByCategory[categoryKey]?.takeIf { it.isNotEmpty() } ?: allModels()
    }
}

object ElectronicsCatalog {
    val categories = listOf(
        ProductCategoryOption("Mobile", "Mobile", "মোবাইল"),
        ProductCategoryOption("Laptop", "Laptop", "ল্যাপটপ"),
        ProductCategoryOption("Computer", "Computer", "কম্পিউটার"),
        ProductCategoryOption("Monitor", "Monitor", "মনিটর"),
        ProductCategoryOption("TV", "TV", "টিভি"),
        ProductCategoryOption("Headphone", "Headphone", "হেডফোন"),
        ProductCategoryOption("Charger", "Charger", "চার্জার"),
        ProductCategoryOption("Smartwatch", "Smartwatch", "স্মার্টওয়াচ"),
        ProductCategoryOption("Accessory", "Accessories", "এক্সেসরিজ"),
        ProductCategoryOption("Other", "Other", "অন্যান্য")
    )

    val brands = listOf(
        BrandCatalogEntry(
            company = "Walton",
            categories = listOf("Mobile", "Laptop", "Computer", "Monitor", "TV", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Walton NEXG N75", "Walton NEXG N74", "Walton NEXG N73", "Walton NEXG N71", "Walton NEXG N70",
                    "Walton NEXG N27", "Walton NEXG N25", "Walton Orbit Y70", "Walton Orbit Y50", "Walton Orbit Y21",
                    "Walton XANON X90", "Walton XANON X21", "Walton Primo ZX4", "Walton Primo RM4"
                ),
                "Laptop" to listOf("Walton Tamarind EX10 Pro", "Walton Prelude N50", "Walton Karonda GX14", "Walton Passion BX5"),
                "Computer" to listOf("Walton UniQ Core i5 Desktop", "Walton UniQ Core i3 PC", "Walton All-in-One PC"),
                "Monitor" to listOf("Walton CiNEMA 24\" IPS FHD", "Walton ACC 22\" Borderless", "Walton ACC 27\" Gaming 165Hz"),
                "TV" to listOf("Walton W43D210 43\" Google TV", "Walton W32D120 32\" HD LED", "Walton W55U230 55\" 4K QLED", "Walton W50U120 50\" 4K Smart"),
                "Charger" to listOf("Walton 20W PD Adapter", "Walton 18W Fast Charger"),
                "Accessory" to listOf("Walton Wireless Mouse", "Walton Mechanical Keyboard", "Walton 1200VA UPS")
            )
        ),
        BrandCatalogEntry(
            company = "Samsung",
            categories = listOf("Mobile", "Laptop", "Monitor", "TV", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Galaxy S25 Ultra", "Galaxy S25+", "Galaxy S25", "Galaxy S24 Ultra", "Galaxy S24+", "Galaxy S24",
                    "Galaxy S24 FE", "Galaxy S23 FE", "Galaxy A56 5G", "Galaxy A55 5G", "Galaxy A36 5G", "Galaxy A35 5G",
                    "Galaxy A26 5G", "Galaxy A25 5G", "Galaxy A16 5G", "Galaxy A15", "Galaxy A06", "Galaxy A05s",
                    "Galaxy M55 5G", "Galaxy M35 5G", "Galaxy M34 5G", "Galaxy M15 5G", "Galaxy F54 5G", "Galaxy F15 5G",
                    "Galaxy Z Fold6", "Galaxy Z Flip6"
                ),
                "Laptop" to listOf("Galaxy Book4 Pro", "Galaxy Book4", "Galaxy Book3 360"),
                "Monitor" to listOf(
                    "Samsung Odyssey G3 24\" 144Hz", "Samsung Odyssey G5 27\" QHD",
                    "Samsung Essential S3 22\" IPS", "Samsung Smart Monitor M7 32\" 4K"
                ),
                "TV" to listOf(
                    "Samsung 43\" Crystal 4K UHD DU7000", "Samsung 55\" QLED 4K Q60D",
                    "Samsung 32\" HD T4300 Smart TV", "Samsung 65\" Neo QLED 4K"
                ),
                "Headphone" to listOf("Galaxy Buds3 Pro", "Galaxy Buds2 Pro", "Galaxy Buds FE"),
                "Charger" to listOf("Samsung 25W Super Fast USB-C", "Samsung 45W PD Adapter", "Samsung 15W Adapter"),
                "Smartwatch" to listOf("Galaxy Watch7", "Galaxy Watch6 Classic", "Galaxy Fit3")
            )
        ),
        BrandCatalogEntry(
            company = "LG",
            categories = listOf("Monitor", "TV"),
            modelsByCategory = mapOf(
                "Monitor" to listOf("LG 24MR400 24\" IPS 100Hz", "LG UltraGear 24GN65R 144Hz", "LG 27UP650 27\" 4K UHD", "LG 22MK600M 22\" IPS"),
                "TV" to listOf("LG 43\" UR7500 4K WebOS", "LG 55\" QNED80 4K Smart", "LG 55\" C4 OLED Evo", "LG 32\" LQ636 Smart LED")
            )
        ),
        BrandCatalogEntry(
            company = "Minister",
            categories = listOf("TV"),
            modelsByCategory = mapOf(
                "TV" to listOf("Minister 32\" Deluxe Smart LED", "Minister 43\" 4K Android TV", "Minister 50\" Voice Control 4K")
            )
        ),
        BrandCatalogEntry(
            company = "Singer",
            categories = listOf("TV"),
            modelsByCategory = mapOf(
                "TV" to listOf("Singer 32\" Frameless Android TV", "Singer 43\" 4K Google TV", "Singer 55\" UHD Smart TV")
            )
        ),
        BrandCatalogEntry(
            company = "Vision",
            categories = listOf("Monitor", "TV"),
            modelsByCategory = mapOf(
                "Monitor" to listOf("Vision 22\" FHD IPS Monitor", "Vision 24\" Frameless Monitor"),
                "TV" to listOf("Vision 32\" G1 Google TV", "Vision 43\" 4K QLED TV", "Vision 55\" Android 4K")
            )
        ),
        BrandCatalogEntry(
            company = "Haier",
            categories = listOf("TV"),
            modelsByCategory = mapOf(
                "TV" to listOf("Haier 43\" K800G Google TV", "Haier 55\" S800QT QLED", "Haier 32\" Smart LED")
            )
        ),
        BrandCatalogEntry(
            company = "Marcel",
            categories = listOf("TV"),
            modelsByCategory = mapOf(
                "TV" to listOf("Marcel 32\" Smart LED", "Marcel 43\" FHD Android TV")
            )
        ),
        BrandCatalogEntry(
            company = "Jamuna",
            categories = listOf("TV"),
            modelsByCategory = mapOf(
                "TV" to listOf("Jamuna 32\" Android TV", "Jamuna 43\" 4K Smart TV")
            )
        ),
        BrandCatalogEntry(
            company = "Xiaomi",
            categories = listOf("Mobile", "Laptop", "Monitor", "TV", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Xiaomi 15 Ultra", "Xiaomi 15", "Xiaomi 14 Ultra", "Xiaomi 14T Pro", "Xiaomi 14T", "Xiaomi 14",
                    "Redmi Note 14 Pro+", "Redmi Note 14 Pro", "Redmi Note 14", "Redmi Note 13 Pro+", "Redmi Note 13 Pro",
                    "Redmi Note 13", "Redmi 14C", "Redmi 13C", "Redmi 13", "Redmi 12", "Redmi A3x", "Redmi A3",
                    "Poco X7 Pro", "Poco X7", "Poco X6 Pro", "Poco F6", "Poco M6 Pro", "Poco M6", "Poco C75"
                ),
                "Laptop" to listOf("Xiaomi Book Pro 14", "RedmiBook 15"),
                "Monitor" to listOf("Xiaomi Monitor A22i 22\" FHD", "Xiaomi Monitor A27i 27\" 100Hz", "Xiaomi Curved Gaming Monitor G34WQi"),
                "TV" to listOf("Xiaomi TV A Pro 43\" 4K", "Xiaomi TV A 32\" Google TV", "Xiaomi TV A Pro 55\" 4K"),
                "Headphone" to listOf("Redmi Buds 5 Pro", "Redmi Buds 5", "Xiaomi Buds 4"),
                "Charger" to listOf("Xiaomi 33W Turbo Charger", "Xiaomi 67W HyperCharge", "Xiaomi 120W HyperCharge"),
                "Smartwatch" to listOf("Redmi Watch 4", "Xiaomi Smart Band 8")
            )
        ),
        BrandCatalogEntry(
            company = "Apple",
            categories = listOf("Mobile", "Laptop", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "iPhone 16 Pro Max", "iPhone 16 Pro", "iPhone 16 Plus", "iPhone 16", "iPhone 16e",
                    "iPhone 15 Pro Max", "iPhone 15 Pro", "iPhone 15 Plus", "iPhone 15",
                    "iPhone 14 Pro Max", "iPhone 14", "iPhone 13"
                ),
                "Laptop" to listOf(
                    "MacBook Air 13\" M3", "MacBook Air 15\" M3", "MacBook Air M2",
                    "MacBook Pro 14\" M3", "MacBook Pro 16\" M3 Max"
                ),
                "Headphone" to listOf("AirPods Pro (2nd Gen)", "AirPods 4", "AirPods Max"),
                "Charger" to listOf("Apple 20W USB-C Adapter", "Apple MagSafe Charger", "Apple 35W Dual USB-C"),
                "Smartwatch" to listOf("Apple Watch Series 10", "Apple Watch Ultra 2", "Apple Watch SE")
            )
        ),
        BrandCatalogEntry(
            company = "Google Pixel",
            categories = listOf("Mobile", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Pixel 9 Pro XL", "Pixel 9 Pro", "Pixel 9", "Pixel 8a", "Pixel 8 Pro", "Pixel 8",
                    "Pixel 7a", "Pixel 7 Pro", "Pixel 7", "Pixel 6a"
                ),
                "Headphone" to listOf("Pixel Buds Pro 2", "Pixel Buds A-Series"),
                "Charger" to listOf("Google 30W USB-C Charger", "Google 45W USB-C Charger"),
                "Smartwatch" to listOf("Pixel Watch 3", "Pixel Watch 2")
            )
        ),
        BrandCatalogEntry(
            company = "Realme",
            categories = listOf("Mobile", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Realme GT 7 Pro", "Realme GT 6", "Realme GT 6T", "Realme 14 Pro+", "Realme 13 Pro+",
                    "Realme 13+ 5G", "Realme 12 Pro+", "Realme 12 5G", "Realme C75", "Realme C67",
                    "Realme C65", "Realme C63", "Realme C61", "Realme C55", "Realme C53",
                    "Realme Note 60", "Realme Note 50", "Realme Narzo 70 Pro", "Realme Narzo 70x"
                ),
                "Headphone" to listOf("Realme Buds Air 5 Pro", "Realme Buds T300", "Realme Buds Wireless 3"),
                "Charger" to listOf("Realme 33W SuperVOOC", "Realme 45W Fast Charger", "Realme 67W SuperVOOC"),
                "Smartwatch" to listOf("Realme Watch 3 Pro", "Realme Watch S")
            )
        ),
        BrandCatalogEntry(
            company = "Oppo",
            categories = listOf("Mobile", "Headphone", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Oppo Reno 13 Pro", "Oppo Reno 13", "Oppo Reno 12 Pro", "Oppo Reno 12", "Oppo Reno 12 F",
                    "Oppo Reno 11 F", "Oppo F27 Pro+", "Oppo F25 Pro", "Oppo A79 5G",
                    "Oppo A60", "Oppo A3 Pro", "Oppo A3x", "Oppo A3", "Oppo A38", "Oppo A18"
                ),
                "Headphone" to listOf("Oppo Enco Air3 Pro", "Oppo Enco Buds2"),
                "Charger" to listOf("Oppo 45W SuperVOOC", "Oppo 67W SuperVOOC", "Oppo 80W SuperVOOC")
            )
        ),
        BrandCatalogEntry(
            company = "Vivo",
            categories = listOf("Mobile", "Headphone", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Vivo V40 Pro", "Vivo V40", "Vivo V40 Lite", "Vivo V30 Pro", "Vivo V30", "Vivo V30e",
                    "Vivo Y200", "Vivo Y100", "Vivo Y36", "Vivo Y29", "Vivo Y28s", "Vivo Y28",
                    "Vivo Y19s", "Vivo Y18", "Vivo Y17s", "Vivo Y03"
                ),
                "Headphone" to listOf("Vivo TWS 3e", "Vivo TWS Air2"),
                "Charger" to listOf("Vivo 44W FlashCharge", "Vivo 80W FlashCharge")
            )
        ),
        BrandCatalogEntry(
            company = "iQOO",
            categories = listOf("Mobile", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("iQOO 13", "iQOO 12", "iQOO Neo 9 Pro", "iQOO Z9s Pro", "iQOO Z9 5G", "iQOO Z9x"),
                "Charger" to listOf("iQOO 80W FlashCharge", "iQOO 120W FlashCharge")
            )
        ),
        BrandCatalogEntry(
            company = "OnePlus",
            categories = listOf("Mobile", "Headphone", "Charger", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "OnePlus 13", "OnePlus 13R", "OnePlus 12", "OnePlus 12R",
                    "OnePlus Nord 4", "OnePlus Nord CE 4", "OnePlus Nord CE 4 Lite", "OnePlus Nord CE 3 Lite"
                ),
                "Headphone" to listOf("OnePlus Buds 3", "OnePlus Nord Buds 2", "OnePlus Bullets Wireless Z2"),
                "Charger" to listOf("OnePlus 80W SuperVOOC", "OnePlus 100W SuperVOOC"),
                "Smartwatch" to listOf("OnePlus Watch 2")
            )
        ),
        BrandCatalogEntry(
            company = "Motorola",
            categories = listOf("Mobile", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Moto Edge 50 Ultra", "Moto Edge 50 Pro", "Moto Edge 50 Fusion", "Moto Edge 40 Neo",
                    "Moto G85 5G", "Moto G64 5G", "Moto G54 5G", "Moto G35", "Moto G24"
                ),
                "Charger" to listOf("Motorola 33W TurboPower", "Motorola 68W TurboPower")
            )
        ),
        BrandCatalogEntry(
            company = "Nothing",
            categories = listOf("Mobile", "Headphone", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Nothing Phone (3a)", "Nothing Phone (2a) Plus", "Nothing Phone (2a)", "Nothing Phone (2)", "CMF Phone 1"),
                "Headphone" to listOf("Nothing Ear (a)", "CMF Buds Pro 2"),
                "Charger" to listOf("Nothing Power 45W")
            )
        ),
        BrandCatalogEntry(
            company = "Honor",
            categories = listOf("Mobile", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Honor Magic6 Pro", "Honor 200 Pro", "Honor 200", "Honor X9c", "Honor X9b",
                    "Honor X8b", "Honor X7c", "Honor X6b", "Honor X5b"
                ),
                "Charger" to listOf("Honor 35W SuperCharge", "Honor 66W SuperCharge")
            )
        ),
        BrandCatalogEntry(
            company = "Huawei",
            categories = listOf("Mobile", "Headphone", "Smartwatch"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Huawei Pura 70 Ultra", "Huawei Nova 13 Pro", "Huawei Nova 12 SE", "Huawei Nova Y72", "Huawei Nova Y61"),
                "Headphone" to listOf("Huawei FreeBuds 5i", "Huawei FreeBuds Pro 3"),
                "Smartwatch" to listOf("Huawei Watch GT 5", "Huawei Band 9")
            )
        ),
        BrandCatalogEntry(
            company = "Tecno",
            categories = listOf("Mobile", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Tecno Phantom V Fold2", "Tecno Camon 30 Pro", "Tecno Camon 30", "Tecno Camon 30S",
                    "Tecno Camon 20 Pro", "Tecno Pova 6 Pro", "Tecno Pova 6 Neo",
                    "Tecno Spark 30 Pro", "Tecno Spark 30C", "Tecno Spark 20 Pro+", "Tecno Spark 20",
                    "Tecno Spark Go 1", "Tecno Pop 9", "Tecno Pop 8"
                ),
                "Charger" to listOf("Tecno 33W Fast Charger", "Tecno 45W Adapter")
            )
        ),
        BrandCatalogEntry(
            company = "Infinix",
            categories = listOf("Mobile", "Laptop", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Infinix Zero 40 5G", "Infinix GT 20 Pro", "Infinix Note 40 Pro+", "Infinix Note 40 Pro",
                    "Infinix Note 40", "Infinix Hot 50 Pro+", "Infinix Hot 50", "Infinix Hot 50i",
                    "Infinix Hot 40 Pro", "Infinix Smart 9", "Infinix Smart 8"
                ),
                "Laptop" to listOf("Infinix INBook Y2 Plus", "Infinix INBook X3"),
                "Charger" to listOf("Infinix 45W All-Round FastCharge")
            )
        ),
        BrandCatalogEntry(
            company = "itel",
            categories = listOf("Mobile", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "itel S25 Ultra", "itel S25", "itel RS4", "itel P65", "itel P55 5G",
                    "itel City 100", "itel A80", "itel A70", "itel A50", "itel Super 26 Ultra"
                ),
                "Charger" to listOf("itel 18W Fast Charger", "itel 45W Adapter"),
                "Accessory" to listOf("itel Buds T11 Pro", "itel PowerBank 10000mAh")
            )
        ),
        BrandCatalogEntry(
            company = "Symphony",
            categories = listOf("Mobile", "Charger"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Symphony Helio 90", "Symphony Helio 80", "Symphony Helio 50", "Symphony Helio 40",
                    "Symphony Z70", "Symphony Z60 Plus", "Symphony Innova 30", "Symphony Innova 20",
                    "Symphony Atom 5", "Symphony Atom 4", "Symphony L67"
                ),
                "Charger" to listOf("Symphony 18W Fast Charger")
            )
        ),
        BrandCatalogEntry(
            company = "Helio",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Helio 90", "Helio 80", "Helio 50", "Helio 40")
            )
        ),
        BrandCatalogEntry(
            company = "Nokia / HMD",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "HMD Skyline", "HMD Crest Max", "HMD Pulse Pro",
                    "Nokia G42 5G", "Nokia C32", "Nokia 3210 4G", "Nokia 215 4G",
                    "Nokia 150", "Nokia 110 4G", "Nokia 105 4G"
                )
            )
        ),
        BrandCatalogEntry(
            company = "Benco",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Benco S1 Pro", "Benco S1", "Benco V91", "Benco V90", "Benco Y11")
            )
        ),
        BrandCatalogEntry(
            company = "ZTE / Nubia",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf(
                    "Nubia Neo 2 5G", "Nubia Focus Pro 5G", "RedMagic 9S Pro",
                    "ZTE Blade V60", "ZTE Blade A55", "ZTE Blade A35"
                )
            )
        ),
        BrandCatalogEntry(
            company = "Maximus",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Maximus P11", "Maximus M8", "Maximus P7 Plus")
            )
        ),
        BrandCatalogEntry(
            company = "Proton",
            categories = listOf("Mobile"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Proton S3", "Proton R2", "Proton B22")
            )
        ),
        BrandCatalogEntry(
            company = "HP",
            categories = listOf("Laptop", "Computer", "Monitor", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("HP Pavilion 15", "HP 15s Core i5", "HP Victus 15 Gaming", "HP Envy x360", "HP EliteBook 840 G10", "HP ProBook 450"),
                "Computer" to listOf("HP Pro Tower 280 G9", "HP Elite Tower 600", "HP All-in-One 24 Core i5", "HP Pavilion Desktop TP01"),
                "Monitor" to listOf("HP M22f 22\" FHD IPS", "HP M24f 24\" Frameless IPS", "HP V27ie G5 27\" FHD"),
                "Charger" to listOf("HP 45W Blue Pin Adapter", "HP 65W USB-C Adapter", "HP 150W Victus Adapter"),
                "Accessory" to listOf("HP 150 Wired Mouse", "HP K1500 Keyboard")
            )
        ),
        BrandCatalogEntry(
            company = "Dell",
            categories = listOf("Laptop", "Computer", "Monitor", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("Dell Inspiron 15 3520", "Dell Vostro 3520", "Dell Latitude 5440", "Dell XPS 13", "Dell G15 Gaming"),
                "Computer" to listOf("Dell OptiPlex 7010 Tower", "Dell Vostro 3910 Desktop", "Dell Inspiron 3020 Desktop"),
                "Monitor" to listOf("Dell E2222H 22\" FHD", "Dell S2421HN 24\" IPS", "Dell P2422H 24\" Pro IPS", "Dell UltraSharp U2723QE 4K"),
                "Charger" to listOf("Dell 65W Round Pin Adapter", "Dell 65W USB-C Charger", "Dell 130W Adapter"),
                "Accessory" to listOf("Dell MS116 Optical Mouse")
            )
        ),
        BrandCatalogEntry(
            company = "Lenovo",
            categories = listOf("Laptop", "Computer", "Monitor", "Headphone", "Charger"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("Lenovo IdeaPad Slim 3", "Lenovo IdeaPad Slim 5", "Lenovo ThinkPad E14", "Lenovo LOQ 15 Gaming", "Lenovo Yoga 7"),
                "Computer" to listOf("Lenovo IdeaCentre 3 Desktop", "Lenovo ThinkCentre M70t", "Lenovo IdeaCentre AIO 3"),
                "Monitor" to listOf("Lenovo L22i-40 22\" IPS", "Lenovo D24-40 24\" FHD", "Lenovo Legion R25i-30 165Hz"),
                "Headphone" to listOf("Lenovo HE05 Neckband", "Lenovo LP40 Pro TWS"),
                "Charger" to listOf("Lenovo 65W Type-C Adapter", "Lenovo 65W Round Pin")
            )
        ),
        BrandCatalogEntry(
            company = "Asus",
            categories = listOf("Laptop", "Computer", "Monitor", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("Asus VivoBook 15", "Asus ZenBook 14 OLED", "Asus TUF Gaming A15", "Asus ROG Strix G16", "Asus ExpertBook B1"),
                "Computer" to listOf("Asus ExpertCenter D500", "Asus Custom Core i5 Gaming PC", "Asus ROG Strix Desktop"),
                "Monitor" to listOf("Asus VZ22EHE 22\" Eye Care", "Asus VY249HF 24\" 100Hz", "Asus TUF VG249Q3A 180Hz"),
                "Charger" to listOf("Asus 65W Type-C Charger", "Asus 150W TUF Adapter"),
                "Accessory" to listOf("Asus TUF M3 Gaming Mouse")
            )
        ),
        BrandCatalogEntry(
            company = "Acer",
            categories = listOf("Laptop", "Computer", "Monitor", "Charger"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("Acer Aspire 5", "Acer Aspire Lite", "Acer Nitro V 15", "Acer Swift Go 14"),
                "Computer" to listOf("Acer Veriton Desktop", "Acer Aspire TC Desktop"),
                "Monitor" to listOf("Acer EK220Q 22\" 100Hz", "Acer Nitro VG240Y 180Hz"),
                "Charger" to listOf("Acer 65W Adapter", "Acer 135W Nitro Charger")
            )
        ),
        BrandCatalogEntry(
            company = "MSI",
            categories = listOf("Laptop", "Monitor"),
            modelsByCategory = mapOf(
                "Laptop" to listOf("MSI Modern 14", "MSI Thin 15 RTX 4050", "MSI Katana 15 Gaming"),
                "Monitor" to listOf("MSI PRO MP223 22\" 100Hz", "MSI PRO MP243X 24\" IPS", "MSI G244F 24\" 170Hz Gaming")
            )
        ),
        BrandCatalogEntry(
            company = "BenQ",
            categories = listOf("Monitor"),
            modelsByCategory = mapOf(
                "Monitor" to listOf("BenQ GW2283 22\" IPS", "BenQ GW2480 24\" Eye-Care", "BenQ MOBIUZ EX2510S 165Hz")
            )
        ),
        BrandCatalogEntry(
            company = "ViewSonic",
            categories = listOf("Monitor"),
            modelsByCategory = mapOf(
                "Monitor" to listOf("ViewSonic VA2215-H 22\" 100Hz", "ViewSonic VA2432-H 24\" IPS", "ViewSonic VX2428 180Hz")
            )
        ),
        BrandCatalogEntry(
            company = "Sony",
            categories = listOf("Mobile", "TV", "Headphone", "Accessory"),
            modelsByCategory = mapOf(
                "Mobile" to listOf("Xperia 1 VI", "Xperia 5 V", "Xperia 10 VI"),
                "TV" to listOf("Sony Bravia 43\" X75K 4K Google TV", "Sony Bravia 55\" X80L 4K", "Sony Bravia 65\" X90L Mini-LED"),
                "Headphone" to listOf("Sony WH-1000XM5", "Sony WH-CH520", "Sony WF-C500", "Sony MDR-ZX110"),
                "Accessory" to listOf("Sony SRS-XB100 Speaker")
            )
        ),
        BrandCatalogEntry(
            company = "Anker",
            categories = listOf("Headphone", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Headphone" to listOf("Soundcore R50i", "Soundcore P20i", "Soundcore Life Q30", "Soundcore Space One"),
                "Charger" to listOf("Anker 20W Nano USB-C", "Anker 30W Nano 3", "Anker 65W GaN Prime", "Anker PowerPort III"),
                "Accessory" to listOf("Anker PowerCore 10000mAh", "Anker PowerLine III USB-C Cable")
            )
        ),
        BrandCatalogEntry(
            company = "Baseus",
            categories = listOf("Headphone", "Charger", "Accessory"),
            modelsByCategory = mapOf(
                "Headphone" to listOf("Baseus Bowie WM02", "Baseus Bowie EZ10", "Baseus Encok D02 Pro"),
                "Charger" to listOf("Baseus 20W Compact Quick Charger", "Baseus 30W GaN5", "Baseus 65W GaN5 Pro"),
                "Accessory" to listOf("Baseus Bipow 10000mAh PowerBank", "Baseus 100W Type-C Cable")
            )
        ),
        BrandCatalogEntry(
            company = "Oraimo",
            categories = listOf("Headphone", "Charger", "Smartwatch", "Accessory"),
            modelsByCategory = mapOf(
                "Headphone" to listOf("Oraimo FreePods 4", "Oraimo FreePods Lite", "Oraimo Shark 4 Neckband", "Oraimo BoomPop 2"),
                "Charger" to listOf("Oraimo AniFast 20W Charger", "Oraimo Firefly 2 Dual USB"),
                "Smartwatch" to listOf("Oraimo Watch 2 Pro", "Oraimo Watch Nova"),
                "Accessory" to listOf("Oraimo Traveler 10000mAh", "Oraimo Slice Link 10000mAh")
            )
        ),
        BrandCatalogEntry(
            company = "JBL",
            categories = listOf("Headphone", "Accessory"),
            modelsByCategory = mapOf(
                "Headphone" to listOf("JBL Tune 510BT", "JBL Tune 720BT", "JBL Wave Beam", "JBL Tune 230NC TWS", "JBL Quantum 100"),
                "Accessory" to listOf("JBL Go 3 Speaker", "JBL Flip 6 Speaker")
            )
        )
    )

    fun brandsForCategory(categoryKey: String): List<BrandCatalogEntry> {
        if (categoryKey.isBlank() || categoryKey == "All" || categoryKey == "Other") return brands
        return brands.filter { categoryKey in it.categories }.ifEmpty { brands }
    }

    fun modelsForCompany(company: String, categoryKey: String): List<String> {
        val brand = brands.firstOrNull { it.company.equals(company.trim(), ignoreCase = true) }
            ?: return emptyList()
        return brand.modelsFor(categoryKey)
    }

    fun inferBrandFromProductName(productName: String, description: String): String {
        val brandPrefix = Regex("Brand:\\s*([^\\n|]+)", RegexOption.IGNORE_CASE).find(description)?.groupValues?.getOrNull(1)?.trim()
        if (!brandPrefix.isNullOrBlank()) {
            val cleaned = brandPrefix.split("Model:").firstOrNull()?.trim().orEmpty()
            if (cleaned.isNotBlank()) return cleaned
        }
        return brands.firstOrNull { productName.contains(it.company, ignoreCase = true) }?.company ?: ""
    }
}

data class ProductSpecMeta(
    val brand: String = "",
    val model: String = "",
    val color: String = "",
    val ram: String = "",
    val rom: String = "",
    val details: String = "",
    val date: String = "",
    val imei: String = "",
    val colorStock: Map<String, Int> = emptyMap()
) {
    fun shortSummary(includeRamRom: Boolean): String = buildList {
        if (model.isNotBlank()) add(model)
        if (color.isNotBlank()) add(color)
        if (includeRamRom) {
            val mem = listOf(ram.trim(), rom.trim()).filter { it.isNotBlank() }.joinToString(" / ")
            if (mem.isNotBlank()) add(mem)
        }
        if (isEmpty() && details.isNotBlank()) add(details)
    }.joinToString(" • ")
}

object ProductSpecUtils {
    private val ACCESSORY_KEYWORDS = listOf(
        "charger", "cable", "cover", "case", "glass", "adapter", "headphone",
        "earphone", "buds", "airpods", "watch", "smartwatch", "monitor", "tv",
        "speaker", "mouse", "keyboard", "powerbank", "power bank", "ups",
        "চার্জার", "কেবল", "কভার", "হেডফোন", "টিভি", "মনিটর", "স্মার্টওয়াচ"
    )

    private val MOBILE_LAPTOP_CATEGORY_KEYS = setOf(
        "mobile", "laptop", "computer", "desktop", "pc",
        "মোবাইল", "ল্যাপটপ", "কম্পিউটার", "ডেক্সটপ", "ডেস্কটপ"
    )
    private val NON_RAM_ROM_CATEGORY_KEYS = setOf(
        "monitor", "tv", "headphone", "charger", "smartwatch", "accessory", "accessories",
        "মনিটর", "টিভি", "হেডফোন", "চার্জার", "স্মার্টওয়াচ", "এক্সেসরিজ"
    )

    private val MOBILE_LAPTOP_PRODUCT_KEYWORDS = listOf(
        "mobile", "phone", "smartphone", "iphone", "galaxy s", "galaxy a", "galaxy m", "galaxy f", "galaxy z",
        "redmi", "poco", "xiaomi 1", "realme ", "oppo ", "vivo ", "oneplus", "tecno", "infinix",
        "symphony", "nexg", "primo", "laptop", "macbook", "notebook", "thinkpad", "ideapad",
        "pavilion", "victus", "elitebook", "probook", "inspiron", "vostro", "latitude", "xps",
        "vivobook", "zenbook", "tuf gaming", "rog strix", "aspire", "nitro", "swift go", "katana",
        "tamarind", "karonda", "inbook", "computer", "desktop", "optiplex", "thinkcentre", "all-in-one",
        "pro tower", "elite tower", "mini pc", "gaming pc", "core i3", "core i5", "core i7", "core i9", "ryzen ",
        "মোবাইল", "স্মার্টফোন", "ল্যাপটপ", "কম্পিউটার", "ডেক্সটপ", "ডেস্কটপ", "পিসি"
    )
    private val STANDALONE_PC_REGEX = Regex("\\bpc\\b")

    private val MOBILE_CATEGORY_KEYS = setOf("mobile", "মোবাইল", "স্মার্টফোন")
    private val MANDATORY_RAM_ROM_CATEGORY_KEYS = setOf("mobile", "laptop", "মোবাইল", "ল্যাপটপ")
    private val OPTIONAL_RAM_ROM_CATEGORY_KEYS = setOf(
        "computer", "desktop", "pc", "tv", "smartwatch",
        "কম্পিউটার", "ডেক্সটপ", "ডেস্কটপ", "টিভি", "স্মার্টওয়াচ"
    )

    fun isMobileCategory(categoryKeyOrName: String): Boolean {
        val cat = categoryKeyOrName.trim().lowercase()
        return cat in MOBILE_CATEGORY_KEYS
    }

    fun isColorRequiredCategory(categoryKeyOrName: String): Boolean = isMobileCategory(categoryKeyOrName)

    fun showsRamRomField(categoryKeyOrName: String): Boolean {
        val cat = categoryKeyOrName.trim().lowercase()
        return cat in MANDATORY_RAM_ROM_CATEGORY_KEYS || cat in OPTIONAL_RAM_ROM_CATEGORY_KEYS
    }

    fun requiresRamRomCategory(categoryKeyOrName: String): Boolean {
        val cat = categoryKeyOrName.trim().lowercase()
        return cat in MANDATORY_RAM_ROM_CATEGORY_KEYS
    }

    fun isRamRomCategory(categoryKeyOrName: String, productName: String = ""): Boolean {
        val cat = categoryKeyOrName.trim().lowercase()
        if (cat in MOBILE_LAPTOP_CATEGORY_KEYS) return true
        if (cat in NON_RAM_ROM_CATEGORY_KEYS) return false
        val nameLower = "$cat $productName".lowercase()
        if (ACCESSORY_KEYWORDS.any { it in nameLower }) return false
        return MOBILE_LAPTOP_PRODUCT_KEYWORDS.any { it in nameLower } ||
            STANDALONE_PC_REGEX.containsMatchIn(nameLower)
    }

    fun normalizeBengaliDigits(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(
                when (ch) {
                    '০' -> '0'
                    '১' -> '1'
                    '২' -> '2'
                    '৩' -> '3'
                    '৪' -> '4'
                    '৫' -> '5'
                    '৬' -> '6'
                    '৭' -> '7'
                    '৮' -> '8'
                    '৯' -> '9'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    fun formatMemoryGb(raw: String): String {
        val clean = normalizeBengaliDigits(raw.trim())
            .replace(Regex("জিবি", RegexOption.IGNORE_CASE), "GB")
            .replace(Regex("টিবি", RegexOption.IGNORE_CASE), "TB")
            .replace(Regex("\\s+"), "")
            .uppercase()
        if (clean.isBlank()) return ""
        val digitsOnly = clean.all { it.isDigit() }
        return if (digitsOnly) "${clean}GB" else clean
    }

    fun stripSpecSuffix(rawName: String): String {
        var result = rawName.trim()
        // Strip trailing pipe-delimited spec segments like "| ColorStock: Black:2, Blue:1 | Color: Black"
        val trailingPipeSpecRegex = Regex(
            "\\s*\\|\\s*(?:colorstock|color_stock|colour_stock|color\\s*stock|color|colors|colour|colours|ram|rom|storage|brand|model|imei|emei|details|note|date|কালার|রঙ|রং|র‍্যাম|রম|আইএমইআই)\\s*[:=][^|]*$",
            RegexOption.IGNORE_CASE
        )
        while (trailingPipeSpecRegex.containsMatchIn(result)) {
            result = result.replace(trailingPipeSpecRegex, "").trim()
        }
        // Repeatedly strip trailing bracketed spec groups like "(6GB/128GB • Black)" or "(Black, Blue)"
        while (result.endsWith(")")) {
            val parenIdx = result.lastIndexOf('(')
            if (parenIdx <= 0) break
            val inner = result.substring(parenIdx + 1, result.length - 1).trim()
            val innerNorm = normalizeBengaliDigits(inner)
            val looksLikeMemory = Regex("\\d+\\s*(gb|tb|mb|জিবি|টিবি)|\\b(ram|rom|storage|র‍্যাম|র্যাম|রম)\\b|\\d+\\s*[/+]\\s*\\d+", RegexOption.IGNORE_CASE)
                .containsMatchIn(innerNorm)
            val looksLikeColor = inner.split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .any { tok ->
                    val cleaned = tok.replace(Regex("^(colou?rs?|কালার|রঙ|রং)\\s*[:=]?\\s*", RegexOption.IGNORE_CASE), "").trim()
                    cleaned.isNotBlank() && isKnownColorToken(cleaned)
                }
            val looksLikeLabel = Regex("^(colou?rs?|ram|rom|storage|brand|model|imei|emei|কালার|রঙ|রং|র‍্যাম|রম|আইএমইআই)\\s*[:=]", RegexOption.IGNORE_CASE)
                .containsMatchIn(inner)
            if (looksLikeMemory || looksLikeColor || looksLikeLabel || inner.contains("•")) {
                result = result.substring(0, parenIdx).trim()
            } else {
                break
            }
        }
        return result.ifBlank { rawName.trim() }
    }

    fun formatLineNameWithSpecs(
        baseName: String,
        color: String = "",
        ram: String = "",
        rom: String = "",
        includeRamRom: Boolean = true,
        imei: String = ""
    ): String {
        val cleanBase = baseName.trim()
        if (cleanBase.isBlank()) return ""
        val c = color.trim()
        val r1 = if (includeRamRom) formatMemoryGb(ram) else ""
        val r2 = if (includeRamRom) formatMemoryGb(rom) else ""
        val cleanImei = imei.trim().replace("|", "").replace("(", "").replace(")", "")
        val memPart = listOf(r1, r2).filter { it.isNotBlank() }.joinToString("/")
        val specTokens = buildList {
            if (memPart.isNotBlank() && !cleanBase.contains(memPart, ignoreCase = true)) {
                val hasR1 = r1.isBlank() || cleanBase.contains(r1, ignoreCase = true)
                val hasR2 = r2.isBlank() || cleanBase.contains(r2, ignoreCase = true)
                if (!(hasR1 && hasR2)) add(memPart)
            }
            if (c.isNotBlank() && !cleanBase.contains(c, ignoreCase = true)) {
                add(c)
            }
            if (cleanImei.isNotBlank() && !cleanBase.contains(cleanImei, ignoreCase = true)) {
                add("IMEI: $cleanImei")
            }
        }
        return if (specTokens.isEmpty()) cleanBase else "$cleanBase (${specTokens.joinToString(" • ")})"
    }

    private val LEADING_STOCK_LABEL_REGEX = Regex(
        "^(?:restock(?:ed)?|stock[\\s\\-_]*in|stock[\\s\\-_]*out|stock|added|add|purchase(?:d)?|entry|initial|opening|web|update(?:d)?|adjust(?:ed)?|স্টক\\s*ইন|স্টক|ক্রয়|ক্রয়|যোগ|নতুন\\s*পণ্য|নতুন|আপডেট)\\s*[:=\\-–—]?\\s*",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_STOCK_NOISE_REGEX = Regex(
        "\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?|in\\s*stock|available|left|স্টক|আছে)\\s*$",
        RegexOption.IGNORE_CASE
    )

    private fun parseQtyToken(rawQty: String): Int? {
        val norm = normalizeBengaliDigits(rawQty.trim())
            .replace(TRAILING_STOCK_NOISE_REGEX, "")
            .replace(Regex("(pcs?|pieces?|পিস|টি|units?|nos?|in\\s*stock|available|left|স্টক|আছে)", RegexOption.IGNORE_CASE), "")
            .trim()
        return norm.toDoubleOrNull()?.toInt()?.takeIf { it >= 0 }
    }

    private fun stripLeadingStockLabel(raw: String): String {
        var cur = raw.trim()
        repeat(2) {
            val next = cur.replace(LEADING_STOCK_LABEL_REGEX, "").trim()
            if (next == cur) return cur
            cur = next
        }
        return cur
    }

    fun parseColorStock(raw: String): Map<String, Int> {
        if (raw.isBlank()) return emptyMap()
        val trimmed = raw.trim()
        // Handle JSON object string e.g. {"Black": 2, "Blue": 1}
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            runCatching {
                val obj = JSONObject(trimmed)
                val map = linkedMapOf<String, Int>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    if (k.isBlank()) continue
                    val v = obj.opt(k)
                    when (v) {
                        is Number -> {
                            val qty = v.toDouble().toInt().takeIf { it >= 0 }
                            if (qty != null && isPlausibleColorStockKey(k)) map[k] = qty
                        }
                        is String -> {
                            val t = v.trim()
                            if ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))) {
                                val nested = parseColorStock(t)
                                if (nested.isNotEmpty()) map.putAll(nested)
                            } else {
                                val qty = parseQtyToken(t)
                                if (qty != null && isPlausibleColorStockKey(k)) map[k] = qty
                            }
                        }
                        is JSONArray -> {
                            map.putAll(parseColorStock(v.toString()))
                        }
                        is JSONObject -> {
                            val nestedQty = listOf(
                                "stock_quantity", "stock", "quantity", "qty", "count", "pcs", "available",
                                "stock_count", "available_qty", "available_stock", "remaining_stock",
                                "in_stock", "on_hand", "quantity_on_hand", "current_stock", "qty_on_hand",
                                "balance", "units", "pieces", "total_qty"
                            ).firstNotNullOfOrNull { qk ->
                                when (val nv = v.opt(qk)) {
                                    is Number -> nv.toDouble().toInt().takeIf { it >= 0 }
                                    is String -> parseQtyToken(nv)
                                    else -> null
                                }
                            }
                            if (nestedQty != null && isPlausibleColorStockKey(k)) {
                                map[k] = nestedQty
                            } else {
                                map.putAll(parseColorStock(v.toString()))
                            }
                        }
                    }
                }
                if (map.isNotEmpty()) return map
            }
        }
        // Handle JSON array string e.g. [{"color":"Black","qty":2}]
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            runCatching {
                val arr = JSONArray(trimmed)
                val map = linkedMapOf<String, Int>()
                for (i in 0 until arr.length()) {
                    val elem = arr.optJSONObject(i) ?: continue
                    val nestedAttr = elem.optJSONObject("attributes")
                        ?: elem.optJSONObject("metadata")
                        ?: elem.optJSONObject("specs")
                    val cName = listOf(
                        "color", "colour", "product_color", "variant_color", "color_name",
                        "colour_name", "color_label", "variant_name", "variant", "shade",
                        "finish", "name", "label", "title"
                    ).firstNotNullOfOrNull { ck ->
                        elem.optString(ck).trim().takeIf { it.isNotBlank() && !it.equals("null", true) }
                            ?: nestedAttr?.optString(ck)?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", true) }
                    }
                    val cQty = listOf(
                        "stock_quantity", "stock", "quantity", "qty", "count", "pcs", "available",
                        "stock_count", "available_qty", "available_stock", "remaining_stock",
                        "in_stock", "on_hand", "quantity_on_hand", "current_stock", "qty_on_hand",
                        "balance", "units", "pieces", "total_qty", "quantity_delta", "delta"
                    ).firstNotNullOfOrNull { qk ->
                        when (val rv = elem.opt(qk)) {
                            is Number -> kotlin.math.abs(rv.toDouble().toInt()).takeIf { it >= 0 }
                            is String -> parseQtyToken(rv)
                            else -> nestedAttr?.opt(qk)?.let { nv ->
                                when (nv) {
                                    is Number -> kotlin.math.abs(nv.toDouble().toInt()).takeIf { it >= 0 }
                                    is String -> parseQtyToken(nv)
                                    else -> null
                                }
                            }
                        }
                    } ?: when (val valRaw = elem.opt("value")) {
                        is Number -> valRaw.toDouble().toInt().takeIf { it >= 0 }
                        is String -> parseQtyToken(valRaw)
                        else -> null
                    }
                    if (!cName.isNullOrBlank() && cQty != null && isPlausibleColorStockKey(cName)) {
                        map[cName] = (map[cName] ?: 0) + cQty
                    }
                }
                if (map.isNotEmpty()) return map
            }
        }

        // Handle embedded JSON fragment inside a longer text string e.g. "Stock: {\"Black\":2,\"Blue\":1}"
        if (trimmed.contains("{") && trimmed.contains("}") && !(trimmed.startsWith("{") && trimmed.endsWith("}"))) {
            Regex("\\{[^{}]{3,400}\\}").findAll(trimmed).forEach { m ->
                val sub = parseColorStock(m.value)
                if (sub.isNotEmpty()) return sub
            }
        }
        if (trimmed.contains("[") && trimmed.contains("]") && !(trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            Regex("\\[[^\\]]{5,800}\\]").findAll(trimmed).forEach { m ->
                val sub = parseColorStock(m.value)
                if (sub.isNotEmpty()) return sub
            }
        }

        val map = linkedMapOf<String, Int>()
        val unwrappedRaw = buildString {
            // Unwrap parenthetical color-stock groups like "Opening stock (Black: 2, Blue: 1)"
            val parenGroups = Regex("\\(([^()]+)\\)").findAll(trimmed).toList()
            if (parenGroups.isNotEmpty() && !trimmed.matches(Regex("^[^(]+\\([0-9০-৯]+\\s*(?:pcs?|pieces?|পিস|টি)?\\)$", RegexOption.IGNORE_CASE))) {
                val useful = parenGroups.map { it.groupValues[1].trim() }
                    .filter { g -> g.contains(Regex("[0-9০-৯]")) && (g.contains(',') || g.contains(':') || g.contains('=') || g.contains(';') || isKnownColorToken(g.replace(Regex("[0-9০-৯]+.*"), "").trim())) }
                if (useful.isNotEmpty()) {
                    append(useful.joinToString(", "))
                } else {
                    append(trimmed)
                }
            } else {
                append(trimmed)
            }
        }
        val normalizedRaw = unwrappedRaw
            // Strip leading free-text clause before " - " when followed by a color:qty pair
            .replace(Regex("^[^,;|\\n]+?\\s+[-–—]\\s+(?=[A-Za-z\\u0980-\\u09FF]+(?:\\s+[A-Za-z\\u0980-\\u09FF]+)?\\s*[:=\\(]?\\s*[0-9০-৯])"), "")
            // Separate "&" / "and" / "এবং" between color-qty items
            .replace(Regex("\\s*(?:&|\\band\\b|\\bএবং\\b)\\s*", RegexOption.IGNORE_CASE), ", ")
            // Separate space-separated "Black:2 White:3", "Black(2) White(3)", "Black 2 Blue 1", "Black 2 pcs Blue 1 pc"
            .replace(Regex("(?<=\\d|\\))\\s+(?=[A-Za-z\\u0980-\\u09FF][A-Za-z\\u0980-\\u09FF\\s]{0,20}[:=\\(])"), ", ")
            .replace(Regex("(?<=\\d)\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?)\\s+(?=[A-Za-z\\u0980-\\u09FF])", RegexOption.IGNORE_CASE), ", ")
            .replace(Regex("(?<=\\d)\\s+(?=[A-Za-z\\u0980-\\u09FF]+(?:\\s+[A-Za-z\\u0980-\\u09FF]+)?\\s*(?:[-–—x×]|\\s)\\s*[0-9০-৯]+)"), ", ")
        normalizedRaw.split(Regex("[,;\\n|/]+"))
            .map { stripLeadingStockLabel(it.trim().removePrefix("(").removeSuffix(")").trim()) }
            .filter { it.isNotBlank() }
            .forEach { entry ->
                // 1. "Black: 2", "Black = 2", "Black: 2 pcs", "Black: ২ পিস"
                val sepIdx = entry.lastIndexOf(':').takeIf { it > 0 } ?: entry.lastIndexOf('=').takeIf { it > 0 } ?: -1
                if (sepIdx > 0) {
                    val colorName = stripLeadingStockLabel(entry.substring(0, sepIdx).trim().removePrefix("(").trim())
                    val qty = parseQtyToken(entry.substring(sepIdx + 1).removeSuffix(")").trim())
                    if (colorName.isNotBlank() && qty != null && isPlausibleColorStockKey(colorName)) {
                        map[colorName] = qty
                        return@forEach
                    }
                }
                // 2. "Black (2)" or "Black (2 pcs)" or "Black (২ পিস)"
                val parenMatch = Regex("^(.+?)\\s*\\(\\s*([0-9০-৯]+(?:\\.[0-9]+)?)\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?)?\\s*\\)$", RegexOption.IGNORE_CASE)
                    .find(entry)
                if (parenMatch != null) {
                    val colorName = stripLeadingStockLabel(parenMatch.groupValues[1].trim())
                    val qty = parseQtyToken(parenMatch.groupValues[2])
                    if (colorName.isNotBlank() && qty != null && isPlausibleColorStockKey(colorName)) {
                        map[colorName] = qty
                        return@forEach
                    }
                }
                // 3. "Black - 2" or "Black – 2 pcs" or "Black x 2"
                val dashMatch = Regex("^(.+?)\\s*(?:[-–—x×])\\s*([0-9০-৯]+(?:\\.[0-9]+)?)\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?)?$", RegexOption.IGNORE_CASE)
                    .find(entry)
                if (dashMatch != null) {
                    val colorName = stripLeadingStockLabel(dashMatch.groupValues[1].trim())
                    val qty = parseQtyToken(dashMatch.groupValues[2])
                    if (colorName.isNotBlank() && qty != null && !colorName.matches(Regex("^\\d+$")) && isPlausibleColorStockKey(colorName)) {
                        map[colorName] = qty
                        return@forEach
                    }
                }
                // 4. "Black 2" or "Midnight Blue 2 pcs"
                val spaceMatch = Regex("^(.+?)\\s+([0-9০-৯]+)\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?)?$", RegexOption.IGNORE_CASE)
                    .find(entry)
                if (spaceMatch != null) {
                    val colorName = stripLeadingStockLabel(spaceMatch.groupValues[1].trim())
                    val qty = parseQtyToken(spaceMatch.groupValues[2])
                    if (colorName.isNotBlank() && qty != null && !colorName.matches(Regex("^\\d+$")) && isPlausibleColorStockKey(colorName)) {
                        map[colorName] = qty
                        return@forEach
                    }
                }
                // 5. Qty-first format: "2 Black", "2 pcs Black", "২ পিস কালো"
                val qtyFirstMatch = Regex("^([0-9০-৯]+)\\s*(?:pcs?|pieces?|পিস|টি|units?|nos?|x|×)?\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(entry)
                if (qtyFirstMatch != null) {
                    val qty = parseQtyToken(qtyFirstMatch.groupValues[1])
                    val colorName = qtyFirstMatch.groupValues[2].trim()
                    if (qty != null && isKnownColorToken(colorName)) {
                        map[colorName] = qty
                    }
                }
            }
        return map
    }

    fun resolveEffectiveColorStock(spec: ProductSpecMeta, totalQty: Double): Map<String, Int> {
        if (spec.colorStock.isNotEmpty()) return spec.colorStock
        val distinctColors = spec.color
            .split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "-" }
            .distinctBy { it.lowercase() }
        val intTotal = totalQty.toInt()
        if (distinctColors.size == 1 && intTotal >= 0) {
            return linkedMapOf(distinctColors.first() to intTotal)
        }
        return emptyMap()
    }

    private val NON_COLOR_STOCK_KEYS = setOf(
        "ram", "rom", "storage", "memory", "price", "cost", "sell", "selling", "purchase", "buying",
        "paid", "due", "cash", "total", "subtotal", "discount", "vat", "tax", "qty", "quantity",
        "stock", "min", "max", "id", "sku", "imei", "emei", "serial", "date", "time", "year",
        "warranty", "battery", "display", "screen", "camera", "size", "weight", "watt", "volt",
        "wattage", "voltage", "frequency", "capacity", "hz", "inch", "mp", "mah", "gb", "tb", "mb",
        "core", "cpu", "gpu", "os", "sim", "band", "nfc", "usb", "type", "brand", "model",
        "category", "unit", "note", "details", "phone", "voucher", "invoice", "receipt", "ref",
        "code", "barcode", "qr", "batch", "lot", "amount", "rate", "url", "number", "no", "count",
        "pct", "percent", "shipping", "delivery", "profit", "margin", "width", "height", "length",
        "depth", "rating", "views", "sold", "version", "page", "limit", "offset", "index", "order",
        "sort", "priority", "status", "active", "inactive", "damaged", "restocked"
    )

    private val NON_COLOR_STOCK_SUFFIXES = listOf(
        "_id", "_at", "_price", "_cost", "_amount", "_total", "_rate", "_url",
        "_code", "_number", "_no", "_count", "_qty", "_stock", "_pct", "_percent"
    )

    fun isPlausibleColorStockKey(rawKey: String): Boolean {
        val cleaned = rawKey.trim()
        if (cleaned.isBlank() || cleaned.length > 36) return false
        if (isKnownColorToken(cleaned)) return true
        val low = cleaned.lowercase()
        if (low in NON_COLOR_STOCK_KEYS || low.any { it.isDigit() }) return false
        if (NON_COLOR_STOCK_SUFFIXES.any { low.endsWith(it) }) return false
        if (NON_COLOR_STOCK_KEYS.any { low == it || low.startsWith("$it ") || low.startsWith("${it}_") }) return false
        // Accept short clean 1-3 word (or hyphenated) color shade names
        return Regex("^[A-Za-z\\u0980-\\u09FF]+(?:[\\s-]+[A-Za-z\\u0980-\\u09FF]+){0,2}$").matches(cleaned)
    }

    private val COLOR_ALIAS_TO_CANON = mapOf(
        "কালো" to "black",
        "সাদা" to "white",
        "লাল" to "red",
        "নীল" to "blue",
        "আকাশী" to "sky blue",
        "আকাশি" to "sky blue",
        "সবুজ" to "green",
        "হলুদ" to "yellow",
        "গোলাপী" to "pink",
        "গোলাপি" to "pink",
        "সোনালী" to "gold",
        "সোনালি" to "gold",
        "গোল্ডেন" to "gold",
        "golden" to "gold",
        "রুপালী" to "silver",
        "রুপালি" to "silver",
        "সিলভার" to "silver",
        "ধূসর" to "gray",
        "grey" to "gray",
        "বেগুনী" to "purple",
        "বেগুনি" to "purple",
        "বাদামী" to "brown",
        "বাদামি" to "brown",
        "কমলা" to "orange",
        "মেরুন" to "maroon",
        "সি গ্রিন" to "teal",
        "টাইটানিয়াম" to "titanium",
        "টাইটানিয়াম" to "titanium"
    )

    fun canonicalColorAliasKey(rawLabel: String): String {
        val stripped = rawLabel.trim()
            .lowercase()
            .replace(Regex("\\s*\\([0-9\\u09E6-\\u09EF]+\\s*(?:pcs?|pc|pieces?|পিস|টি)?\\)\\s*$"), "")
            .replace(Regex("\\s*(?:colou?r|কালার|রঙ|রং)$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return COLOR_ALIAS_TO_CANON[stripped] ?: stripped
    }

    fun findColorStockQty(colorLabel: String, colorStock: Map<String, Int>): Int? {
        if (colorStock.isEmpty()) return null
        val exact = colorLabel.trim().lowercase().replace(Regex("\\s+"), " ")
        colorStock.entries.firstOrNull {
            it.key.trim().lowercase().replace(Regex("\\s+"), " ") == exact
        }?.let { return it.value }
        val alias = canonicalColorAliasKey(colorLabel)
        colorStock.entries.firstOrNull { canonicalColorAliasKey(it.key) == alias }?.let { return it.value }
        // Safe unambiguous fallback when one side has a shade modifier (e.g. "Black" vs "Midnight Black")
        if (alias.length >= 3) {
            val matches = colorStock.entries.filter { entry ->
                val ek = canonicalColorAliasKey(entry.key)
                Regex("\\b${Regex.escape(alias)}\\b").containsMatchIn(ek) ||
                    (ek.length >= 3 && Regex("\\b${Regex.escape(ek)}\\b").containsMatchIn(alias))
            }
            if (matches.size == 1) return matches.first().value
        }
        return null
    }

    /**
     * Parses an encoded IMEI string (e.g. "Black: 355111, 355222, Blue: 358333" or "355111, 355222")
     * into a map of canonical color key -> ordered distinct IMEIs. Unlabelled IMEIs are stored under "".
     */
    fun parseColorImeis(rawImei: String): Map<String, List<String>> {
        if (rawImei.isBlank()) return emptyMap()
        val result = linkedMapOf<String, MutableList<String>>()
        val tokens = rawImei
            .split(Regex("[,;|\\n]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        var activeColorKey = ""
        for (token in tokens) {
            val colonIdx = token.indexOf(':')
            if (colonIdx > 0) {
                val rawLabel = token.substring(0, colonIdx).trim()
                val rawValues = token.substring(colonIdx + 1).trim()
                val candidateKey = canonicalColorAliasKey(rawLabel)
                if (candidateKey.isNotBlank() && isKnownColorToken(rawLabel)) {
                    activeColorKey = candidateKey
                    if (rawValues.isNotBlank()) {
                        val bucket = result.getOrPut(activeColorKey) { mutableListOf() }
                        rawValues.split(Regex("[/\\s]+"))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it.any(Char::isDigit) }
                            .forEach { imei -> if (imei !in bucket) bucket.add(imei) }
                    }
                    continue
                } else if (rawLabel.equals("imei", ignoreCase = true) || rawLabel.equals("emei", ignoreCase = true)) {
                    val cleaned = rawValues.trim()
                    if (cleaned.isNotBlank()) {
                        val bucket = result.getOrPut(activeColorKey) { mutableListOf() }
                        if (cleaned !in bucket) bucket.add(cleaned)
                    }
                    continue
                }
            }
            val cleanedToken = token.trim()
            if (cleanedToken.isNotBlank()) {
                val bucket = result.getOrPut(activeColorKey) { mutableListOf() }
                if (cleanedToken !in bucket) bucket.add(cleanedToken)
            }
        }
        return result.filterValues { it.isNotEmpty() }
    }

    fun findColorImeis(colorLabel: String, colorImeis: Map<String, List<String>>): List<String> {
        if (colorImeis.isEmpty() || colorLabel.isBlank()) return emptyList()
        val alias = canonicalColorAliasKey(colorLabel)
        colorImeis[alias]?.takeIf { it.isNotEmpty() }?.let { return it }
        colorImeis.entries.firstOrNull { (k, _) ->
            k.isNotBlank() && canonicalColorAliasKey(k) == alias
        }?.value?.takeIf { it.isNotEmpty() }?.let { return it }
        if (alias.length >= 3) {
            val matches = colorImeis.entries.filter { (k, _) ->
                if (k.isBlank()) return@filter false
                val ek = canonicalColorAliasKey(k)
                Regex("\\b${Regex.escape(alias)}\\b").containsMatchIn(ek) ||
                    (ek.length >= 3 && Regex("\\b${Regex.escape(ek)}\\b").containsMatchIn(alias))
            }
            if (matches.size == 1) return matches.first().value
        }
        return emptyList()
    }

    fun findUnassignedImeis(colorImeis: Map<String, List<String>>): List<String> =
        colorImeis[""].orEmpty()

    /**
     * Resolves per-color stock counts for a product:
     * 1. Explicit colorStock on the product's own description/specs/name.
     * 2. Aggregated per-color balance derived from stockMovements for this product (handles web
     *    stock-in entries where color breakdown is logged on movements rather than the product row).
     * 3. Matching stock entry vouchers for this product when movements do not carry color counts.
     * 4. Single-color fallback mapping the single color to total stockQuantity.
     */
    fun resolveColorStockForProduct(
        product: ProductDto,
        spec: ProductSpecMeta,
        movements: List<StockMovementDto>,
        vouchers: List<StockEntryVoucherDto> = emptyList()
    ): Map<String, Int> {
        if (spec.colorStock.isNotEmpty()) return spec.colorStock
        if (movements.isNotEmpty()) {
            val acc = linkedMapOf<String, Int>()
            val keyCanon = mutableMapOf<String, String>()
            var sawPositiveInbound = false
            movements
                .asSequence()
                .filter { it.productId == product.id && it.note.isNotBlank() }
                .sortedBy { it.createdAt.orEmpty() }
                .forEach { mv ->
                    val mvSpec = parseSpec(mv.note)
                    val deltaSign = if (StockSyncUtils.signedMovementDelta(mv) >= 0.0) 1 else -1
                    if (mvSpec.colorStock.isNotEmpty()) {
                        if (deltaSign > 0 && mvSpec.colorStock.values.any { it > 0 }) {
                            sawPositiveInbound = true
                        }
                        mvSpec.colorStock.forEach { (rawColor, rawQty) ->
                            val norm = canonicalColorAliasKey(rawColor)
                            val label = keyCanon.getOrPut(norm) { rawColor.trim() }
                            acc[label] = ((acc[label] ?: 0) + deltaSign * rawQty).coerceAtLeast(0)
                        }
                    } else {
                        val singleColor = mvSpec.color
                            .split(Regex("[,;/•+&]"))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != "-" }
                            .distinctBy { canonicalColorAliasKey(it) }
                        val qtyInt = kotlin.math.abs(StockSyncUtils.signedMovementDelta(mv)).toInt()
                        if (singleColor.size == 1 && qtyInt > 0) {
                            if (deltaSign > 0) sawPositiveInbound = true
                            val rawColor = singleColor.first()
                            val norm = canonicalColorAliasKey(rawColor)
                            val label = keyCanon.getOrPut(norm) { rawColor }
                            acc[label] = ((acc[label] ?: 0) + deltaSign * qtyInt).coerceAtLeast(0)
                        }
                    }
                }
            if (sawPositiveInbound && acc.isNotEmpty()) return acc
        }
        if (vouchers.isNotEmpty()) {
            val acc = linkedMapOf<String, Int>()
            val keyCanon = mutableMapOf<String, String>()
            vouchers
                .asSequence()
                .filter { it.productId == product.id }
                .sortedBy { it.createdAt.orEmpty() }
                .forEach { v ->
                    val vSpec = parseSpec("${v.productName} | ${v.note}")
                    if (vSpec.colorStock.isNotEmpty()) {
                        vSpec.colorStock.forEach { (rawColor, rawQty) ->
                            val norm = canonicalColorAliasKey(rawColor)
                            val label = keyCanon.getOrPut(norm) { rawColor.trim() }
                            acc[label] = ((acc[label] ?: 0) + rawQty).coerceAtLeast(0)
                        }
                    } else {
                        val singleColor = vSpec.color
                            .split(Regex("[,;/•+&]"))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != "-" }
                            .distinctBy { canonicalColorAliasKey(it) }
                        val qtyInt = v.quantity.toInt().coerceAtLeast(0)
                        if (singleColor.size == 1 && qtyInt > 0) {
                            val rawColor = singleColor.first()
                            val norm = canonicalColorAliasKey(rawColor)
                            val label = keyCanon.getOrPut(norm) { rawColor }
                            acc[label] = ((acc[label] ?: 0) + qtyInt).coerceAtLeast(0)
                        }
                    }
                }
            if (acc.isNotEmpty()) return acc
        }
        return resolveEffectiveColorStock(spec, product.stockQuantity)
    }

    fun encodeColorStock(colorStock: Map<String, Int>): String {
        return colorStock.entries
            .filter { it.key.isNotBlank() }
            .joinToString(", ") { (k, v) ->
                "${k.trim().replace("|", "").replace(":", "").replace(",", "")}:${v.coerceAtLeast(0)}"
            }
    }

    fun encodeDescription(
        brand: String = "",
        model: String = "",
        color: String = "",
        ram: String = "",
        rom: String = "",
        details: String = "",
        date: String = "",
        imei: String = "",
        colorStock: Map<String, Int> = emptyMap(),
        includeRamRom: Boolean = true
    ): String {
        fun cleanVal(v: String): String = v.trim().replace("|", ",").replace("\n", " ")
        val resolvedColor = cleanVal(color).ifBlank {
            colorStock.keys.map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
        }
        return buildList {
            cleanVal(brand).takeIf { it.isNotBlank() }?.let { add("Brand: $it") }
            cleanVal(model).takeIf { it.isNotBlank() }?.let { add("Model: $it") }
            resolvedColor.takeIf { it.isNotBlank() }?.let { add("Color: $it") }
            encodeColorStock(colorStock).takeIf { it.isNotBlank() }?.let { add("ColorStock: $it") }
            if (includeRamRom) {
                formatMemoryGb(cleanVal(ram)).takeIf { it.isNotBlank() }?.let { add("RAM: $it") }
                formatMemoryGb(cleanVal(rom)).takeIf { it.isNotBlank() }?.let { add("ROM: $it") }
            }
            cleanVal(imei).takeIf { it.isNotBlank() }?.let { add("IMEI: $it") }
            cleanVal(details).takeIf { it.isNotBlank() }?.let { add("Details: $it") }
            cleanVal(date).takeIf { it.isNotBlank() }?.let { add("Date: $it") }
        }.joinToString(" | ")
    }

    private val COLOR_KEY_ALIASES = setOf(
        "color", "colors", "colour", "colours",
        "product color", "product_color", "product_colors",
        "variant color", "variant_color", "variant_colors",
        "available_colors", "color_name", "color_options",
        "variant", "shade", "finish",
        "কালার", "রঙ", "রং"
    )

    private val KNOWN_SPEC_KEY_PATTERN =
        "(?:brand|company|ব্র্যান্ড|কোম্পানি|model|মডেল|colou?rs?[ _]?stock(?:[ _]?(?:map|json|list|details))?|colou?r[ _]?wise[ _]?(?:stock|qty)|colou?r[ _]?qty(?:[ _]?map)?|colou?r[ _]?info|colou?r[ _]?quantities|colou?r[ _]?breakdown|colou?r[ _]?variants|colou?r[ _]?counts|colou?r[ _]?distribution|stock[ _]?by[ _]?colou?r|stock[ _]?colou?rs|stock[ _]?map|stock[ _]?breakdown|stock[ _]?details|variant[ _]?stock|variant[ _]?quantities|selected[ _]?colou?rs|sold[ _]?colou?rs|colou?rs?|product[ _]?colou?rs?|variant[ _]?colou?rs?|available[ _]?colou?rs?|color[ _]?name|color[ _]?options|variant|shade|finish|কালার|রঙ|রং|ram|র‍্যাম|র্যাম|rom|storage|internal[ _]?storage|রম|স্টোরেজ|imei|emei|ইএমআই|আইএমইআই|details?|note|description|date)"

    private val COMMA_BEFORE_KEY_REGEX = Regex(
        ",\\s*(?=$KNOWN_SPEC_KEY_PATTERN\\s*[:=])",
        RegexOption.IGNORE_CASE
    )

    private val KNOWN_COLOR_PHRASES = listOf(
        // Compound shades first so they match before single words
        "natural titanium", "black titanium", "blue titanium", "white titanium", "desert titanium",
        "space gray", "space grey", "space black", "phantom black", "midnight black", "midnight green",
        "midnight blue", "obsidian black", "cosmic black", "awesome black", "awesome white", "awesome navy",
        "awesome lilac", "awesome iceblue", "ice blue", "sky blue", "dark blue", "navy blue",
        "deep blue", "light blue", "pacific blue", "sierra blue", "alpine green", "rose gold",
        "dark gray", "dark grey", "light gray", "light grey", "matte black", "jet black", "glossy black",
        "light green", "dark green", "sea green", "mint green", "olive green", "emerald green",
        "forest green", "pearl white", "frost white", "glacier white", "crystal black", "mystic blue",
        "starlight", "midnight", "obsidian", "graphite", "charcoal", "champagne", "lavender",
        "burgundy", "emerald", "turquoise", "titanium",
        "black", "white", "silver", "gray", "grey", "blue", "navy", "green",
        "red", "crimson", "gold", "golden", "pink", "rose", "purple", "violet", "orange", "yellow",
        "amber", "brown", "chocolate", "maroon", "cyan", "aqua", "teal", "coral", "peach",
        "beige", "cream", "ivory", "mint", "lime", "olive", "sage", "bronze", "copper",
        "lilac", "pearl",
        // Bengali color words
        "কালো", "সাদা", "লাল", "নীল", "সবুজ", "হলুদ", "গোলাপী", "গোলাপি",
        "সোনালী", "সোনালি", "রুপালী", "সিলভার", "ধূসর", "আকাশী", "বেগুনী",
        "বেগুনি", "বাদামী", "বাদামি", "কমলা", "মেরুন", "সি গ্রিন", "টাইটানিয়াম"
    )

    private val KNOWN_COLOR_WORD_BOUNDARY_REGEX = Regex(
        KNOWN_COLOR_PHRASES.joinToString("|") { phrase ->
            val escaped = Regex.escape(phrase)
            val isAscii = phrase.all { it.code < 128 }
            if (isAscii) "\\b$escaped\\b" else escaped
        },
        RegexOption.IGNORE_CASE
    )

    private val COMMON_RAM_VALUES = setOf(2, 3, 4, 6, 8, 12, 16, 18, 24, 32, 64)
    private val COMMON_ROM_VALUES = setOf(16, 32, 64, 128, 256, 512, 1024, 2048)

    fun isKnownColorToken(rawToken: String): Boolean {
        val cleaned = rawToken.trim()
        if (cleaned.isBlank()) return false
        val words = cleaned.split(Regex("\\s+"))
        if (words.size > 3) return false
        return KNOWN_COLOR_WORD_BOUNDARY_REGEX.containsMatchIn(cleaned)
    }

    private fun mergeDistinctColors(existing: String, incoming: String): String {
        val parts = linkedMapOf<String, String>()
        listOf(existing, incoming).forEach { raw ->
            raw.split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "-" }
                .forEach { token ->
                    val k = token.lowercase()
                    if (!parts.containsKey(k)) parts[k] = token
                }
        }
        return parts.values.joinToString(", ")
    }

    private fun extractColorFromJsonValue(raw: Any?): String {
        return when (raw) {
            null, JSONObject.NULL -> ""
            is String -> raw.trim()
            is JSONArray -> buildList {
                for (i in 0 until raw.length()) {
                    val elem = raw.opt(i)
                    when (elem) {
                        is String -> elem.trim().takeIf { it.isNotBlank() }?.let { add(it) }
                        is JSONObject -> {
                            listOf("color", "colour", "name", "label", "value").firstNotNullOfOrNull { k ->
                                elem.optString(k).takeIf { it.isNotBlank() && it != "null" }
                            }?.let { add(it.trim()) }
                        }
                    }
                }
            }.joinToString(", ")
            is JSONObject -> {
                listOf("color", "colour", "name", "label", "value").firstNotNullOfOrNull { k ->
                    raw.optString(k).takeIf { it.isNotBlank() && it != "null" }
                }?.trim().orEmpty()
            }
            else -> ""
        }
    }

    private fun parseJsonSpec(jsonText: String): ProductSpecMeta? {
        return runCatching {
            val obj = JSONObject(jsonText)
            var brand = ""
            var model = ""
            var color = ""
            var ram = ""
            var rom = ""
            var date = ""
            var imei = ""
            val colorStock = linkedMapOf<String, Int>()
            val detailParts = mutableListOf<String>()

            val keys = obj.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val key = rawKey.trim().lowercase()
                val rawVal = obj.opt(rawKey)
                if (rawVal == null || rawVal == JSONObject.NULL) continue
                val strVal = when (rawVal) {
                    is JSONArray -> extractColorFromJsonValue(rawVal)
                    is JSONObject -> rawVal.toString()
                    else -> rawVal.toString().trim()
                }
                if (strVal.isBlank() || strVal.equals("null", ignoreCase = true)) continue
                when (key) {
                    "brand", "company", "ব্র্যান্ড", "কোম্পানি" -> brand = strVal
                    "model", "মডেল" -> model = strVal
                    in COLOR_KEY_ALIASES -> {
                        val parsedArrayStock = if (rawVal is JSONArray) parseColorStock(rawVal.toString()) else emptyMap()
                        if (parsedArrayStock.isNotEmpty()) {
                            colorStock.putAll(parsedArrayStock)
                            color = mergeDistinctColors(color, parsedArrayStock.keys.joinToString(", "))
                        } else {
                            val c = extractColorFromJsonValue(rawVal)
                            val inlineStock = parseColorStock(c)
                            if (inlineStock.isNotEmpty()) {
                                colorStock.putAll(inlineStock)
                                color = mergeDistinctColors(color, inlineStock.keys.joinToString(", "))
                            } else if (c.isNotBlank()) {
                                color = mergeDistinctColors(color, c)
                            }
                        }
                    }
                    "colorstock", "color_stock", "color_stocks", "colour_stock", "colours_stock", "color_quantities",
                    "colour_quantities", "color_breakdown", "colour_breakdown", "stock_by_color",
                    "colors_stock", "variant_stock", "variants_stock", "color_variant_stock", "color_stock_map",
                    "colorstockmap", "color_variants", "color_stock_list", "color_stock_details",
                    "color_stock_qty", "variant_quantities", "color_counts", "stock_details", "color_wise_stock",
                    "colour_wise_stock", "color_wise_qty", "color_qty", "color_qty_map", "qty_by_color",
                    "colors_qty", "colour_qty", "stock_map", "stock_breakdown", "color_stock_json",
                    "color_info", "stock_colors", "color_distribution", "selected_colors", "sold_colors",
                    "stock", "available_stock", "quantities" -> {
                        val parsed = when (rawVal) {
                            is JSONObject -> parseColorStock(rawVal.toString())
                            is JSONArray -> parseColorStock(rawVal.toString())
                            else -> parseColorStock(strVal)
                        }
                        colorStock.putAll(parsed)
                        if (parsed.isNotEmpty()) {
                            color = mergeDistinctColors(color, parsed.keys.joinToString(", "))
                        }
                    }
                    "imei", "emei", "imei_number", "imei_numbers", "ইএমআই", "আইএমইআই" -> imei = strVal
                    "variants", "options", "product_variants", "variants_json" -> {
                        if (rawVal is JSONArray) {
                            val fromVariantsColors = mutableListOf<String>()
                            for (i in 0 until rawVal.length()) {
                                val item = rawVal.optJSONObject(i) ?: continue
                                var variantColor = ""
                                listOf(
                                    "color", "colour", "product_color", "variant_color", "color_name",
                                    "colour_name", "color_label", "variant_name", "shade", "finish", "name", "label"
                                ).forEach { ck ->
                                    val v = extractColorFromJsonValue(item.opt(ck))
                                    if (v.isNotBlank()) {
                                        if (variantColor.isBlank()) variantColor = v
                                        fromVariantsColors.add(v)
                                    }
                                }
                                if (variantColor.isNotBlank()) {
                                    val vQty = listOf(
                                        "stock_quantity", "stock", "quantity", "qty", "count", "pcs", "available",
                                        "stock_count", "available_qty", "available_stock", "remaining_stock",
                                        "in_stock", "on_hand", "quantity_on_hand", "current_stock", "qty_on_hand",
                                        "balance", "units", "pieces", "total_qty"
                                    ).firstNotNullOfOrNull { qk ->
                                        when (val rv = item.opt(qk)) {
                                            is Number -> rv.toDouble().toInt().takeIf { it >= 0 }
                                            is String -> parseQtyToken(rv)
                                            else -> null
                                        }
                                    }
                                    if (vQty != null) {
                                        colorStock[variantColor] = (colorStock[variantColor] ?: 0) + vQty
                                    }
                                }
                                if (ram.isBlank()) {
                                    listOf("ram", "ram_gb", "memory").forEach { rk ->
                                        val v = item.optString(rk).trim()
                                        if (ram.isBlank() && v.isNotBlank() && v != "null") ram = formatMemoryGb(v)
                                    }
                                }
                                if (rom.isBlank()) {
                                    listOf("rom", "rom_gb", "storage", "internal_storage").forEach { sk ->
                                        val v = item.optString(sk).trim()
                                        if (rom.isBlank() && v.isNotBlank() && v != "null") rom = formatMemoryGb(v)
                                    }
                                }
                            }
                            if (fromVariantsColors.isNotEmpty()) {
                                color = mergeDistinctColors(color, fromVariantsColors.joinToString(", "))
                            }
                        }
                    }
                    "ram", "ram_gb", "memory", "র‍্যাম", "র্যাম" -> ram = formatMemoryGb(strVal)
                    "rom", "rom_gb", "storage", "internal_storage", "রম", "স্টোরেজ" -> rom = formatMemoryGb(strVal)
                    "details", "detail", "note", "description" -> detailParts.add(strVal)
                    "date" -> date = strVal
                    else -> if (rawVal !is JSONObject) detailParts.add("$rawKey: $strVal")
                }
            }
            ProductSpecMeta(
                brand = brand,
                model = model,
                color = color,
                ram = ram,
                rom = rom,
                details = detailParts.joinToString(", "),
                date = date,
                imei = imei,
                colorStock = colorStock
            )
        }.getOrNull()
    }

    fun extractRamRom(rawText: String): Pair<String, String> {
        if (rawText.isBlank()) return "" to ""
        val norm = normalizeBengaliDigits(rawText)
            .replace(Regex("জিবি", RegexOption.IGNORE_CASE), "GB")
            .replace(Regex("টিবি", RegexOption.IGNORE_CASE), "TB")

        var ram = ""
        var rom = ""

        // 1. Explicit labeled RAM/ROM (English or Bengali)
        Regex("(?:ram|র‍্যাম|র্যাম)\\s*[:=\\-]?\\s*(\\d{1,3}\\s*(?:GB|TB)?)", RegexOption.IGNORE_CASE)
            .find(norm)?.groupValues?.get(1)?.let { ram = formatMemoryGb(it) }
        Regex("(?:rom|storage|internal\\s*storage|রম|স্টোরেজ)\\s*[:=\\-]?\\s*(\\d{1,4}\\s*(?:GB|TB)?)", RegexOption.IGNORE_CASE)
            .find(norm)?.groupValues?.get(1)?.let { rom = formatMemoryGb(it) }
        if (ram.isNotBlank() && rom.isNotBlank()) return ram to rom

        // 2. Paired formats like "6GB/128GB", "6/128GB", "6+128GB", "6GB 128GB", "6/128"
        val unitPair = Regex("(\\d{1,2})\\s*(?:GB)?\\s*[/+\\- ]\\s*(\\d{2,4})\\s*(GB|TB)", RegexOption.IGNORE_CASE)
            .find(norm)
        if (unitPair != null) {
            val first = unitPair.groupValues[1].toIntOrNull()
            val second = unitPair.groupValues[2].toIntOrNull()
            val secondUnit = unitPair.groupValues[3].uppercase()
            if (first != null && second != null && first in COMMON_RAM_VALUES &&
                (secondUnit == "TB" || (second in COMMON_ROM_VALUES && second > first))
            ) {
                if (ram.isBlank()) ram = "${first}GB"
                if (rom.isBlank()) rom = "${second}$secondUnit"
                return ram to rom
            }
        }

        // 3. Bare slash/plus pair like "6/128" or "8+256"
        val barePair = Regex("\\b(\\d{1,2})\\s*[/+]\\s*(\\d{2,4})\\b").find(norm)
        if (barePair != null) {
            val first = barePair.groupValues[1].toIntOrNull()
            val second = barePair.groupValues[2].toIntOrNull()
            if (first != null && second != null && first in COMMON_RAM_VALUES && second in COMMON_ROM_VALUES && second > first) {
                if (ram.isBlank()) ram = "${first}GB"
                if (rom.isBlank()) rom = "${second}GB"
                return ram to rom
            }
        }

        // 4. Individual GB/TB tokens inside brackets or text (e.g. "6GB" / "128GB")
        val memMatches = Regex("(\\d{1,4})\\s*(GB|TB)", RegexOption.IGNORE_CASE).findAll(norm).toList()
        if (memMatches.size >= 2) {
            val parsed = memMatches.mapNotNull { m ->
                val num = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val unit = m.groupValues[2].uppercase()
                val gbEq = if (unit == "TB") num * 1024 else num
                Triple(num, unit, gbEq)
            }.sortedBy { it.third }
            if (parsed.size >= 2) {
                val low = parsed.first()
                val high = parsed.last()
                if (low.third < high.third && low.third <= 64 && high.third >= 16) {
                    if (ram.isBlank()) ram = "${low.first}${low.second}"
                    if (rom.isBlank()) rom = "${high.first}${high.second}"
                }
            }
        }
        return ram to rom
    }

    fun ramRomDisplayLine(spec: ProductSpecMeta, isBn: Boolean): String {
        val r = formatMemoryGb(spec.ram)
        val s = formatMemoryGb(spec.rom)
        return when {
            r.isNotBlank() && s.isNotBlank() -> if (isBn) "র‍্যাম: $r • রম: $s" else "RAM: $r • ROM: $s"
            r.isNotBlank() -> if (isBn) "র‍্যাম: $r" else "RAM: $r"
            s.isNotBlank() -> if (isBn) "রম: $s" else "ROM: $s"
            else -> ""
        }
    }

    fun extractColorFromName(name: String): String {
        if (name.isBlank()) return ""
        val candidates = mutableListOf<String>()

        // 1. Content inside parentheses: e.g. "iPhone 15 Pro (128GB • Natural Titanium)"
        Regex("\\(([^)]+)\\)").findAll(name).forEach { match ->
            candidates.add(match.groupValues[1])
        }
        // 2. Trailing segment after "-", "–", "|", or "•"
        val trailing = name.split(Regex("\\s*[–\\-|•]\\s*"))
        if (trailing.size > 1) {
            candidates.add(trailing.last())
        }

        val found = linkedMapOf<String, String>()
        candidates.forEach { segment ->
            segment.split(Regex("[,;/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.matches(Regex("\\d+\\s*(gb|tb|mb|mah|w|hz|inch|জিবি|\")", RegexOption.IGNORE_CASE)) }
                .forEach { part ->
                    val cleaned = part.replace(
                        Regex("^colou?rs?\\s*[:=]?\\s*|^কালার\\s*[:=]?\\s*|^রঙ\\s*[:=]?\\s*|^রং\\s*[:=]?\\s*", RegexOption.IGNORE_CASE),
                        ""
                    ).trim()
                    if (cleaned.isBlank()) return@forEach
                    val words = cleaned.split(Regex("\\s+"))
                    val matchesKnown = KNOWN_COLOR_WORD_BOUNDARY_REGEX.containsMatchIn(cleaned)
                    if (matchesKnown && words.size <= 3) {
                        val key = cleaned.lowercase()
                        if (!found.containsKey(key)) found[key] = cleaned
                    } else if (matchesKnown) {
                        KNOWN_COLOR_WORD_BOUNDARY_REGEX.findAll(cleaned).forEach { m ->
                            val token = m.value.trim()
                            val key = token.lowercase()
                            if (token.isNotBlank() && !found.containsKey(key)) found[key] = token
                        }
                    }
                }
        }

        // 3. Fallback: whole-word known color phrase directly in the name (e.g. "Samsung A15 Blue" or "iPhone 15 Natural Titanium")
        if (found.isEmpty()) {
            val cleanNoParens = stripSpecSuffix(name)
            KNOWN_COLOR_WORD_BOUNDARY_REGEX.findAll(cleanNoParens).forEach { m ->
                val token = m.value.trim()
                val key = token.lowercase()
                if (token.isNotBlank() && !found.containsKey(key)) found[key] = token
            }
        }
        return found.values.joinToString(", ")
    }

    fun mergeDescriptionSpecs(primaryDesc: String, fallbackDesc: String): String {
        if (fallbackDesc.isBlank()) return primaryDesc
        if (primaryDesc.isBlank()) return fallbackDesc
        val p = parseSpec(primaryDesc)
        val f = parseSpec(fallbackDesc)
        val mergedColor = mergeDistinctColors(p.color, f.color)
        val mergedBrand = p.brand.ifBlank { f.brand }
        val mergedModel = p.model.ifBlank { f.model }
        val mergedRam = formatMemoryGb(p.ram.ifBlank { f.ram })
        val mergedRom = formatMemoryGb(p.rom.ifBlank { f.rom })
        val mergedDetails = p.details.ifBlank { f.details }
        val mergedDate = p.date.ifBlank { f.date }
        val mergedImei = p.imei.ifBlank { f.imei }
        val mergedColorStock = linkedMapOf<String, Int>().apply {
            putAll(f.colorStock)
            putAll(p.colorStock)
        }
        return encodeDescription(
            brand = mergedBrand,
            model = mergedModel,
            color = mergedColor,
            ram = mergedRam,
            rom = mergedRom,
            details = mergedDetails,
            date = mergedDate,
            imei = mergedImei,
            colorStock = mergedColorStock,
            includeRamRom = mergedRam.isNotBlank() || mergedRom.isNotBlank()
        )
    }

    fun parseProductSpec(product: ProductDto): ProductSpecMeta {
        val base = parseSpec(product.description)
        val nameColorStock = if (base.colorStock.isEmpty()) {
            Regex("\\(([^)]+)\\)").findAll(product.name)
                .map { parseColorStock(it.groupValues[1]).filterKeys { k -> isKnownColorToken(k) } }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
        } else emptyMap()
        val mergedColorStock = if (base.colorStock.isNotEmpty()) base.colorStock else nameColorStock
        val resolvedColor = base.color.ifBlank {
            mergedColorStock.keys.joinToString(", ").ifBlank { extractColorFromName(product.name) }
        }
        val (nameRam, nameRom) = if (base.ram.isBlank() || base.rom.isBlank()) {
            extractRamRom(product.name)
        } else "" to ""
        val resolvedRam = formatMemoryGb(base.ram.ifBlank { nameRam })
        val resolvedRom = formatMemoryGb(base.rom.ifBlank { nameRom })
        return base.copy(
            color = resolvedColor,
            ram = resolvedRam,
            rom = resolvedRom,
            colorStock = mergedColorStock
        )
    }

    fun parseSpec(description: String): ProductSpecMeta {
        if (description.isBlank()) return ProductSpecMeta()
        val trimmed = description.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            parseJsonSpec(trimmed)?.let { parsed ->
                val (r, s) = if (parsed.ram.isBlank() || parsed.rom.isBlank()) extractRamRom(parsed.details) else "" to ""
                return parsed.copy(
                    ram = formatMemoryGb(parsed.ram.ifBlank { r }),
                    rom = formatMemoryGb(parsed.rom.ifBlank { s })
                )
            }
        }

        var brand = ""
        var model = ""
        var color = ""
        var ram = ""
        var rom = ""
        var date = ""
        var imei = ""
        val colorStock = linkedMapOf<String, Int>()
        val detailParts = mutableListOf<String>()

        trimmed.split(Regex("[|\\n•;]+"))
            .flatMap { segment -> segment.split(COMMA_BEFORE_KEY_REGEX) }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { token ->
                val colonIdx = token.indexOf(':')
                val equalsIdx = token.indexOf('=')
                val dashMatch = if (colonIdx <= 0 && equalsIdx <= 0) {
                    Regex("^($KNOWN_SPEC_KEY_PATTERN)\\s*-\\s*(.+)$", RegexOption.IGNORE_CASE).find(token)
                } else null

                val key: String?
                val value: String?
                when {
                    colonIdx > 0 && (equalsIdx <= 0 || colonIdx < equalsIdx) -> {
                        key = token.substring(0, colonIdx).trim().lowercase()
                        value = token.substring(colonIdx + 1).trim()
                    }
                    equalsIdx > 0 -> {
                        key = token.substring(0, equalsIdx).trim().lowercase()
                        value = token.substring(equalsIdx + 1).trim()
                    }
                    dashMatch != null -> {
                        key = dashMatch.groupValues[1].trim().lowercase()
                        value = dashMatch.groupValues[2].trim()
                    }
                    else -> {
                        key = null
                        value = null
                    }
                }

                if (key != null && !value.isNullOrBlank()) {
                    when (key) {
                        "brand", "company", "ব্র্যান্ড", "কোম্পানি" -> brand = value
                        "model", "মডেল" -> model = value
                        in COLOR_KEY_ALIASES -> {
                            val inlineStock = parseColorStock(value)
                            if (inlineStock.isNotEmpty()) {
                                colorStock.putAll(inlineStock)
                                color = mergeDistinctColors(color, inlineStock.keys.joinToString(", "))
                            } else {
                                color = mergeDistinctColors(color, value)
                            }
                        }
                        "colorstock", "color_stock", "color_stocks", "colour_stock", "colours_stock", "color stock",
                        "colour stock", "color_quantities", "colour_quantities", "color_breakdown",
                        "colour_breakdown", "stock_by_color", "colors_stock", "variant_stock", "variants_stock",
                        "color_variant_stock", "color_stock_map", "colorstockmap", "color_variants",
                        "color_stock_list", "color_stock_details", "color_stock_qty", "variant_quantities",
                        "color_counts", "stock_details", "color_wise_stock", "colour_wise_stock", "color_wise_qty",
                        "color_qty", "color_qty_map", "qty_by_color", "colors_qty", "colour_qty", "stock_map",
                        "stock_breakdown", "color_stock_json", "color_info", "stock_colors",
                        "color_distribution", "selected_colors", "sold_colors", "stock", "available_stock",
                        "quantities", "কালার স্টক", "রঙ স্টক", "রং স্টক", "কালার ও স্টক", "রঙ ও স্টক" -> {
                            val parsedMap = parseColorStock(value)
                            colorStock.putAll(parsedMap)
                            if (parsedMap.isNotEmpty()) {
                                color = mergeDistinctColors(color, parsedMap.keys.joinToString(", "))
                            }
                        }
                        "imei", "emei", "imei_number", "imei_numbers", "ইএমআই", "আইএমইআই" -> imei = value
                        "ram", "র‍্যাম", "র্যাম" -> ram = formatMemoryGb(value)
                        "rom", "storage", "internal_storage", "রম", "স্টোরেজ" -> rom = formatMemoryGb(value)
                        "details", "detail", "note", "description" -> {
                            val nestedColorStock = parseColorStock(value).filterKeys { isKnownColorToken(it) }
                            if (nestedColorStock.isNotEmpty()) {
                                colorStock.putAll(nestedColorStock)
                                color = mergeDistinctColors(color, nestedColorStock.keys.joinToString(", "))
                            } else {
                                detailParts.add(value)
                            }
                        }
                        "date" -> date = value
                        else -> {
                            // Handle direct color:qty pairs emitted by web apps (e.g. "Black: 2 | Blue: 1")
                            val rawKeyText = when {
                                colonIdx > 0 && (equalsIdx <= 0 || colonIdx < equalsIdx) -> token.substring(0, colonIdx).trim()
                                equalsIdx > 0 -> token.substring(0, equalsIdx).trim()
                                else -> key
                            }
                            val qtyVal = parseQtyToken(value)
                            if (qtyVal != null && isKnownColorToken(rawKeyText)) {
                                colorStock[rawKeyText] = qtyVal
                                color = mergeDistinctColors(color, rawKeyText)
                            } else {
                                detailParts.add(token)
                            }
                        }
                    }
                } else if (key == null) {
                    detailParts.add(token)
                }
            }

        // Recover unlabeled colors, per-color stock counts & RAM/ROM from plain-text web descriptions
        val remainingDetails = mutableListOf<String>()
        detailParts.forEach { part ->
            val cleanedPart = part.trim().removePrefix("(").removeSuffix(")").trim()
            val parsedPartStock = parseColorStock(cleanedPart).filterKeys { isPlausibleColorStockKey(it) }
            val subTokens = cleanedPart.split(Regex("[,/•+&]|\\band\\b|\\bএবং\\b", RegexOption.IGNORE_CASE))
                .map { it.trim().removePrefix("(").removeSuffix(")").trim() }
                .filter { it.isNotBlank() }
            when {
                parsedPartStock.isNotEmpty() -> {
                    colorStock.putAll(parsedPartStock)
                    color = mergeDistinctColors(color, parsedPartStock.keys.joinToString(", "))
                }
                color.isBlank() && subTokens.isNotEmpty() && subTokens.all { isKnownColorToken(it) } -> {
                    color = mergeDistinctColors(color, subTokens.joinToString(", "))
                }
                else -> remainingDetails.add(part)
            }
        }
        if (color.isBlank() && colorStock.isNotEmpty()) {
            color = colorStock.keys.joinToString(", ")
        }
        if (color.isBlank()) {
            val foundColors = KNOWN_COLOR_WORD_BOUNDARY_REGEX.findAll(trimmed)
                .map { it.value.trim() }
                .filter { it.isNotBlank() }
                .toList()
            if (foundColors.isNotEmpty()) {
                color = mergeDistinctColors(color, foundColors.joinToString(", "))
            }
        }
        if (ram.isBlank() || rom.isBlank()) {
            val (extRam, extRom) = extractRamRom(trimmed)
            if (ram.isBlank() && extRam.isNotBlank()) ram = extRam
            if (rom.isBlank() && extRom.isNotBlank()) rom = extRom
        }

        return ProductSpecMeta(
            brand = brand,
            model = model,
            color = color,
            ram = formatMemoryGb(ram),
            rom = formatMemoryGb(rom),
            details = remainingDetails.joinToString(", "),
            date = date,
            imei = imei,
            colorStock = colorStock
        )
    }

    fun sortProductsNewestFirst(products: List<ProductDto>): List<ProductDto> =
        products.sortedByDescending { DateUtils.parseIsoMillis(it.createdAt) }
}

data class PurchasePeriodTotals(
    val allTime: Double = 0.0,
    val day: Double = 0.0,
    val month: Double = 0.0,
    val year: Double = 0.0
)

object PurchaseMetricsCalculator {
    private const val SYSTEM_MANUAL_SALE_SKU = "HN-SYS-MANUAL-SALE"
    private const val LEGACY_MANUAL_SALE_SKU = "HN-MANUAL-SALE"

    private fun isManualSaleCarrierSku(sku: String?): Boolean {
        val clean = sku.orEmpty().trim()
        return clean.equals(SYSTEM_MANUAL_SALE_SKU, ignoreCase = true) ||
            clean.equals(LEGACY_MANUAL_SALE_SKU, ignoreCase = true)
    }

    private fun isManualSaleRecord(
        sale: SaleDto,
        stockMovements: List<StockMovementDto>,
        invoicesBySaleId: Map<String, InvoiceDto>,
        invoicesByNo: Map<String, InvoiceDto>,
        extraManualSaleIds: Set<String>
    ): Boolean {
        if (sale.id in extraManualSaleIds) return true
        if (InvoiceSyncUtils.isManualSaleText(sale.notes)) return true
        if (sale.notes.contains("hn-manual-sale", ignoreCase = true)) return true
        if (sale.invoiceNumber.isNotBlank()) {
            val invNo = sale.invoiceNumber
            val hasManualMv = stockMovements.any { mv ->
                mv.note.contains(invNo, ignoreCase = true) &&
                    (InvoiceSyncUtils.isManualSaleText(mv.note) ||
                        mv.note.contains("hn-manual-sale", ignoreCase = true))
            }
            if (hasManualMv) return true
        }
        val inv = invoicesBySaleId[sale.id] ?: invoicesByNo[sale.invoiceNumber]
        if (inv != null && inv.itemsSnapshot.any {
                InvoiceSyncUtils.isManualSaleText(it.productName) ||
                    it.productName.contains("hn-manual-sale", ignoreCase = true)
            }
        ) {
            return true
        }
        return false
    }

    private fun findManualSaleMatchInPurchases(
        sale: SaleDto,
        cost: Double,
        uniquePurchases: List<PurchaseDto>,
        consumedPurchaseIndices: Set<Int>
    ): Int? {
        val saleInvNo = sale.invoiceNumber.trim()
        if (saleInvNo.isNotBlank()) {
            val byInv = uniquePurchases.indexOfFirstIndexedOrNull(consumedPurchaseIndices) { pur ->
                pur.notes.contains(saleInvNo, ignoreCase = true)
            }
            if (byInv != null) return byInv
        }
        val saleDate = DateUtils.localDateKey(sale.createdAt)
        return uniquePurchases.indexOfFirstIndexedOrNull(consumedPurchaseIndices) { pur ->
            val pDate = DateUtils.localDateKey(pur.createdAt)
            val isManualPur = pur.supplierName.equals("Manual Sale Stock", ignoreCase = true) ||
                pur.supplierName.contains("manual", ignoreCase = true) ||
                InvoiceSyncUtils.isManualSaleText(pur.supplierName) ||
                InvoiceSyncUtils.isManualSaleText(pur.notes)
            isManualPur && pDate == saleDate && kotlin.math.abs(pur.grandTotal - cost) < 1.0
        }
    }

    /**
     * Returns Web or App manual sales with positive purchase cost (`costOfGoodsSold > 0`)
     * that do not already have a matching `PurchaseDto` row, preventing double-counting.
     */
    fun unmatchedManualSalePurchases(
        sales: List<SaleDto>,
        purchases: List<PurchaseDto>,
        stockMovements: List<StockMovementDto> = emptyList(),
        invoices: List<InvoiceDto> = emptyList(),
        extraManualSaleIds: Set<String> = emptySet()
    ): List<Pair<SaleDto, Double>> {
        if (sales.isEmpty()) return emptyList()
        val uniquePurchases = purchases.distinctBy { it.id }
        val uniqueMovements = stockMovements.distinctBy { it.id }
        val invBySaleId = invoices.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
        val invByNo = invoices.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber }
        val consumedPurchaseIndices = mutableSetOf<Int>()
        val result = mutableListOf<Pair<SaleDto, Double>>()

        sales.distinctBy { it.id }.forEach { sale ->
            val cost = CurrencyFormatter.round2((sale.costOfGoodsSold ?: 0.0).coerceAtLeast(0.0))
            if (cost <= 0.0) return@forEach
            if (!isManualSaleRecord(sale, uniqueMovements, invBySaleId, invByNo, extraManualSaleIds)) {
                return@forEach
            }
            val matchedPurIdx = findManualSaleMatchInPurchases(sale, cost, uniquePurchases, consumedPurchaseIndices)
            if (matchedPurIdx != null) {
                consumedPurchaseIndices += matchedPurIdx
                return@forEach
            }
            result.add(sale to cost)
        }
        return result
    }

    /**
     * Sums purchase cost of manual sales (Web or App) whose cost is not already
     * represented by an active product with positive on-hand stock quantity.
     */
    fun manualSalePurchaseCostNotInOnHandStock(
        sales: List<SaleDto>,
        stockMovements: List<StockMovementDto> = emptyList(),
        invoices: List<InvoiceDto> = emptyList(),
        products: List<ProductDto> = emptyList(),
        extraManualSaleIds: Set<String> = emptySet()
    ): Double {
        if (sales.isEmpty()) return 0.0
        val uniqueMovements = stockMovements.distinctBy { it.id }
        val invBySaleId = invoices.filter { it.saleId.isNotBlank() }.associateBy { it.saleId }
        val invByNo = invoices.filter { it.invoiceNumber.isNotBlank() }.associateBy { it.invoiceNumber }
        val prodById = products.distinctBy { it.id }.associateBy { it.id }

        val total = sales.distinctBy { it.id }.sumOf { sale ->
            val cost = (sale.costOfGoodsSold ?: 0.0).coerceAtLeast(0.0)
            if (cost <= 0.0) return@sumOf 0.0
            if (!isManualSaleRecord(sale, uniqueMovements, invBySaleId, invByNo, extraManualSaleIds)) {
                return@sumOf 0.0
            }
            // Skip only if a linked non-carrier product currently still holds positive on-hand stock
            val linkedActiveStock = if (sale.invoiceNumber.isNotBlank()) {
                uniqueMovements.any { mv ->
                    if (!mv.note.contains(sale.invoiceNumber, ignoreCase = true)) return@any false
                    val prod = prodById[mv.productId] ?: return@any false
                    !isManualSaleCarrierSku(prod.sku) &&
                        !prod.status.equals("inactive", ignoreCase = true) &&
                        prod.stockQuantity > 0.0
                }
            } else false
            if (!linkedActiveStock) cost else 0.0
        }
        return CurrencyFormatter.round2(total)
    }

    fun computeTotals(
        purchases: List<PurchaseDto>,
        stockVouchers: List<StockEntryVoucherDto>,
        stockMovements: List<StockMovementDto>,
        products: List<ProductDto>,
        targetDateKey: String = DateUtils.todayKey(),
        deletedVoucherIds: Set<String> = emptySet(),
        sales: List<SaleDto> = emptyList(),
        invoices: List<InvoiceDto> = emptyList(),
        extraManualSaleIds: Set<String> = emptySet()
    ): PurchasePeriodTotals {
        val entries = mutableListOf<Pair<String?, Double>>()
        val uniquePurchases = purchases.distinctBy { it.id }
        val uniqueVouchers = stockVouchers.distinctBy { it.id }.filterNot { it.id in deletedVoucherIds }
        val uniqueMovements = stockMovements.distinctBy { it.id }.filterNot { "synth-mv-${it.id}" in deletedVoucherIds }
        val realProducts = products
            .distinctBy { it.id }
            .filterNot {
                isManualSaleCarrierSku(it.sku) ||
                    it.status.equals("inactive", ignoreCase = true)
            }
        val realProductIds = realProducts.map { it.id }.toSet()
        val prodById = realProducts.associateBy { it.id }

        // 1. Explicit supplier purchase invoices (primary authoritative source matching SQL & Website)
        val purchaseNumbersLower = mutableSetOf<String>()
        val purchaseDateAmounts = mutableListOf<Pair<String, Double>>()
        uniquePurchases.forEach { p ->
            if (p.grandTotal > 0.0 || (p.id.startsWith("adj-pur-") && p.grandTotal != 0.0)) {
                entries.add(p.createdAt to p.grandTotal)
                val isEditRestock = p.purchaseNumber.startsWith("PUR-ED-", ignoreCase = true) ||
                    p.notes.startsWith("Product edit restock:", ignoreCase = true) ||
                    p.id.startsWith("adj-pur-")
                if (!isEditRestock) {
                    p.purchaseNumber.trim().lowercase().takeIf { it.isNotBlank() }?.let { purchaseNumbersLower += it }
                    purchaseDateAmounts += DateUtils.localDateKey(p.createdAt) to p.grandTotal
                }
            }
        }

        // 2. Authoritative server stock_in movements (non-purchase restocks & opening stock entries)
        //    Deduplicate any stock_in movement whose note references a purchase number or matches
        //    an explicit purchase invoice on the same date so web purchases are never double-counted.
        val inboundMoveProductIds = mutableSetOf<String>()
        val voucherCostByProdAndQty = mutableMapOf<Pair<String, Int>, MutableList<Double>>()
        uniqueVouchers.forEach { v ->
            if (!v.entryType.equals("purchase", ignoreCase = true) && v.productId in realProductIds) {
                val unitCost = if (v.unitPurchasePrice > 0.0) v.unitPurchasePrice
                else if (v.quantity > 0.0 && v.totalCostValue > 0.0) v.totalCostValue / v.quantity
                else 0.0
                if (unitCost > 0.0) {
                    voucherCostByProdAndQty
                        .getOrPut(v.productId to v.quantity.toInt()) { mutableListOf() }
                        .add(unitCost)
                }
            }
        }

        val consumedPurchaseMatches = mutableSetOf<Int>()
        uniqueMovements.forEach { mv ->
            if (mv.productId !in realProductIds) return@forEach
            val typeLower = mv.movementType.lowercase()
            val signedDelta = StockSyncUtils.signedMovementDelta(mv)
            if ((typeLower == "stock_in" || typeLower == "purchase") && signedDelta > 0.0) {
                inboundMoveProductIds += mv.productId
            }
            if (typeLower == "stock_in" && signedDelta > 0.0) {
                val noteLow = mv.note.lowercase()
                val mentionsPurchaseNo = purchaseNumbersLower.any { it.length >= 3 && noteLow.contains(it) } ||
                    noteLow.startsWith("purchase ") || noteLow.contains("purchase #") || noteLow.contains("purchase:")
                val matchedCosts = voucherCostByProdAndQty[mv.productId to signedDelta.toInt()]
                val voucherUnitCost = if (!matchedCosts.isNullOrEmpty()) matchedCosts.removeAt(0) else null
                val unitCost = voucherUnitCost ?: (prodById[mv.productId]?.purchasePrice?.coerceAtLeast(0.0) ?: 0.0)
                val cost = CurrencyFormatter.round2(signedDelta * unitCost)
                if (mentionsPurchaseNo) return@forEach
                if (cost > 0.0) {
                    val mvDate = DateUtils.localDateKey(mv.createdAt)
                    val samePurchaseIdx = purchaseDateAmounts.indexOfFirstIndexedOrNull(consumedPurchaseMatches) { (pDate, pAmt) ->
                        pDate == mvDate && kotlin.math.abs(pAmt - cost) < 1.0
                    }
                    if (samePurchaseIdx != null) {
                        consumedPurchaseMatches += samePurchaseIdx
                        return@forEach
                    }
                    entries.add(mv.createdAt to cost)
                }
            }
        }

        // 3. Only add pending offline local-prod-* vouchers that do not yet have a server stock_movement
        uniqueVouchers.forEach { v ->
            if (v.entryType.equals("new_product", ignoreCase = true) &&
                v.productId.startsWith("local-") &&
                v.productId in realProductIds &&
                v.productId !in inboundMoveProductIds
            ) {
                val cost = if (v.totalCostValue > 0.0) v.totalCostValue
                else CurrencyFormatter.round2(v.quantity.coerceAtLeast(0.0) * v.unitPurchasePrice.coerceAtLeast(0.0))
                if (cost > 0.0) {
                    entries.add(v.createdAt to cost)
                    inboundMoveProductIds += v.productId
                }
            }
        }

        // 4. Legacy backfill ONLY for products that have zero inbound stock_in/purchase movements
        val movementNetByProd = uniqueMovements
            .filter { it.productId in realProductIds }
            .groupBy { it.productId }
            .mapValues { (_, list) -> list.sumOf { StockSyncUtils.signedMovementDelta(it) } }
        realProducts.forEach { prod ->
            if (prod.id !in inboundMoveProductIds) {
                val netMoves = movementNetByProd[prod.id] ?: 0.0
                val initialQty = (prod.stockQuantity - netMoves).coerceAtLeast(0.0)
                val unitCost = prod.purchasePrice?.coerceAtLeast(0.0) ?: 0.0
                val cost = CurrencyFormatter.round2(initialQty * unitCost)
                if (cost > 0.0) {
                    entries.add(prod.createdAt to cost)
                }
            }
        }

        // 5. Web or App manual sales with purchase cost (costOfGoodsSold > 0) missing a purchases row
        if (sales.isNotEmpty()) {
            unmatchedManualSalePurchases(
                sales = sales,
                purchases = uniquePurchases,
                stockMovements = uniqueMovements,
                invoices = invoices,
                extraManualSaleIds = extraManualSaleIds
            ).forEach { (sale, cost) ->
                entries.add(sale.createdAt to cost)
            }
        }

        var allTime = 0.0
        var day = 0.0
        var month = 0.0
        var year = 0.0
        entries.forEach { (iso, amount) ->
            allTime += amount
            if (targetDateKey.isNotBlank()) {
                if (DateUtils.isSameLocalDate(iso, targetDateKey)) day += amount
                if (DateUtils.isSameLocalMonth(iso, targetDateKey)) month += amount
                if (DateUtils.isSameLocalYear(iso, targetDateKey)) year += amount
            }
        }
        return PurchasePeriodTotals(
            allTime = CurrencyFormatter.round2(allTime),
            day = CurrencyFormatter.round2(day),
            month = CurrencyFormatter.round2(month),
            year = CurrencyFormatter.round2(year)
        )
    }

    private inline fun <T> List<T>.indexOfFirstIndexedOrNull(
        excluded: Set<Int>,
        predicate: (T) -> Boolean
    ): Int? {
        for (i in indices) {
            if (i !in excluded && predicate(this[i])) return i
        }
        return null
    }
}

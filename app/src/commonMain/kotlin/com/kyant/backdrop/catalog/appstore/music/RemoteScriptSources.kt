package com.kyant.backdrop.catalog.appstore.music

/** One built-in remote script offered by the pdone/lx-music-source list. */
data class RemoteScriptSource(
    val id: String,
    val name: String,
    val url: String,
    /** Lower-case SHA-256 of the exact script bytes at [PDONE_CATALOG_COMMIT]. */
    val sha256: String,
)

/** Pinned pdone/lx-music-source commit for the built-in catalogue. */
const val PDONE_CATALOG_COMMIT: String = "6e1489f1657299c2276da6304f10a9a09370c84d"

private const val PDONE_RAW_BASE =
    "https://raw.githubusercontent.com/pdone/lx-music-source/$PDONE_CATALOG_COMMIT"

/**
 * Built-in catalogue matching the "在线导入" links published in
 * https://github.com/pdone/lx-music-source .
 *
 * Every URL is pinned to [PDONE_CATALOG_COMMIT] and every script is verified
 * against its SHA-256 before import. The Android importer automatically
 * retries raw GitHub URLs through gh-proxy.org; mirror responses must match
 * the same hash too.
 */
val PdoneScriptSources: List<RemoteScriptSource> =
    listOf(
        RemoteScriptSource(
            "changqing",
            "ChangQing",
            "$PDONE_RAW_BASE/changqing/latest.js",
            "6a942987c1e111a113376fbf8ff9fb677c487058f16ce792779c72f69c4ed6de",
        ),
        RemoteScriptSource(
            "feichangdao",
            "FeiChangDao",
            "$PDONE_RAW_BASE/feichangdao/latest.js",
            "49486cab064e64d5ad63723e670c44ee55eadadcc790ccf493351fbde64284d7",
        ),
        RemoteScriptSource(
            "fish",
            "Fish",
            "$PDONE_RAW_BASE/fish/latest.js",
            "33c2a263934bf915f091f5c8d0ec5439e3a40b6274727f41f76bb5b806ec271b",
        ),
        RemoteScriptSource(
            "flower",
            "Flower",
            "$PDONE_RAW_BASE/flower/latest.js",
            "15c166987edde41cf5917b3160c0ab253ff17e5e6bc6765c9eaa11a822c4aa97",
        ),
        RemoteScriptSource(
            "grass",
            "Grass",
            "$PDONE_RAW_BASE/grass/latest.js",
            "d694275f382427d3fef809fc77338ef014dc330af710cca6b3233ece8740510f",
        ),
        RemoteScriptSource(
            "helloworld",
            "HelloWorld",
            "$PDONE_RAW_BASE/helloworld/latest.js",
            "12d7a289647b4f4ff8b94d4b27d06a55b7ca9b9be6ac89c602cac2052eced723",
        ),
        RemoteScriptSource(
            "huanyin",
            "HuanYin",
            "$PDONE_RAW_BASE/huanyin/latest.js",
            "4a81129240ecae3ebf6b42f28c73e2d37bbcb6fccac9a73a401d90cdd36bee5f",
        ),
        RemoteScriptSource(
            "huibq",
            "Huibq",
            "$PDONE_RAW_BASE/huibq/latest.js",
            "a9adeb456690b523008038224091cee31977606302d79082eb06adb3c75c9146",
        ),
        RemoteScriptSource(
            "hyw",
            "HYW",
            "$PDONE_RAW_BASE/hyw/latest.js",
            "aed5c0cf66239f76781a68c03958bb940ba0c73b896f52c1a1b80b5c27b3a8ba",
        ),
        RemoteScriptSource(
            "ikun",
            "ikun",
            "$PDONE_RAW_BASE/archive/ikun/latest.js",
            "8db6c45bc225f1f15fc2e96f7d9ad3bf2e49dd1f2a998cdf23704185ea41fe89",
        ),
        RemoteScriptSource(
            "jiexiang",
            "JieXiang",
            "$PDONE_RAW_BASE/jiexiang/latest.js",
            "088bb5d6daf0b416c01e90fe6ba011936f141ee90f11fe7aed0fd3c5b00ef563",
        ),
        RemoteScriptSource(
            "juhe",
            "JuheApi",
            "$PDONE_RAW_BASE/juhe/latest.js",
            "f7a661f01af7ea23035d5fac3b89d7c756372fc8a64bbfd649918f8a101cbf33",
        ),
        RemoteScriptSource(
            "lx",
            "LX",
            "$PDONE_RAW_BASE/lx/latest.js",
            "243415bed434b9e0d3562d724acc16b1d0703d7ee161a943b8ad0b9b1413f550",
        ),
        RemoteScriptSource(
            "qdy",
            "QDY",
            "$PDONE_RAW_BASE/qdy/latest.js",
            "ee8470a3752be598b1215209b6f4ffd7fd53af67d54a8b458cebe110e5610911",
        ),
        RemoteScriptSource(
            "qingliang",
            "QingLiang",
            "$PDONE_RAW_BASE/qingliang/latest.js",
            "f5d589c4ebe583800b25fe12e35dfd4f807f1758bfbea83054df4b9a4f95aa29",
        ),
        RemoteScriptSource(
            "sixyin",
            "SixYin",
            "$PDONE_RAW_BASE/archive/sixyin/latest.js",
            "a407ffe0ab23c29cd32ce249b83e61c8e2b70719895f16034566ad7557282785",
        ),
        RemoteScriptSource(
            "suyin",
            "SuYin",
            "$PDONE_RAW_BASE/suyin/latest.js",
            "d10c9c28823b5c2ce4e3fef3b25b8ff16d2d165bd0883e2b866900ef7c0dc0ee",
        ),
        RemoteScriptSource(
            "xinghai",
            "XingHai",
            "$PDONE_RAW_BASE/xinghai/latest.js",
            "32354bd9c539e15c96cf3c3bbeff862ea446b17097eb40730ed0a14b3f400cee",
        ),
        RemoteScriptSource(
            "xinglan",
            "XingLan",
            "$PDONE_RAW_BASE/xinglan/latest.js",
            "d186346cec8f813dc447bebcc4d5a29a5ad41f62c90102edb196d67cc870eaf2",
        ),
        RemoteScriptSource(
            "yuningxi",
            "YuNingXi",
            "$PDONE_RAW_BASE/yuningxi/latest.js",
            "5dd4752c16c17f7bab45dccf87dcd3f3c2a6e251e62bad68bde9554bfd275f79",
        ),
    )

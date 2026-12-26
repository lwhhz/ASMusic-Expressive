#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <memory>
#include <string>
#include <vector>

#include "fileref.h"
#include "tfilestream.h"
#include "tpropertymap.h"
#include "tstring.h"
#include "tvariant.h"

namespace {

constexpr size_t kMaxShortText = 16 * 1024;
constexpr size_t kMaxComment = 48 * 1024;
constexpr size_t kMaxLyrics = 256 * 1024;
constexpr int kMaxArtworkBytes = 16 * 1024 * 1024;

std::string trimUtf8(std::string value) {
    size_t start = 0;
    while (start < value.size() && (static_cast<unsigned char>(value[start]) <= 0x20)) ++start;
    size_t end = value.size();
    while (end > start && (static_cast<unsigned char>(value[end - 1]) <= 0x20)) --end;
    return value.substr(start, end - start);
}

std::string capUtf8(std::string value, size_t maxBytes) {
    if (value.size() <= maxBytes) return value;
    size_t cut = maxBytes;
    // Do not leave a partial UTF-8 sequence at the end of capped text.
    while (cut > 0 && (static_cast<unsigned char>(value[cut]) & 0xC0) == 0x80) --cut;
    return value.substr(0, cut);
}

std::string first(const TagLib::PropertyMap &map, const char *key, size_t maxBytes) {
    const auto it = map.find(key);
    if (it == map.end()) return {};
    for (const auto &item : it->second) {
        auto text = trimUtf8(item.to8Bit(true));
        if (!text.empty()) return capUtf8(text, maxBytes);
    }
    return {};
}

std::string longest(const TagLib::PropertyMap &map, const char *key, size_t maxBytes) {
    const auto it = map.find(key);
    if (it == map.end()) return {};
    std::string best;
    for (const auto &item : it->second) {
        auto text = trimUtf8(item.to8Bit(true));
        if (text.size() > best.size()) best = std::move(text);
    }
    return capUtf8(best, maxBytes);
}

int leadingInt(const std::string &value) {
    int result = 0;
    int digits = 0;
    for (char c : value) {
        if (c < '0' || c > '9') break;
        if (digits >= 6) break;
        result = result * 10 + (c - '0');
        ++digits;
    }
    return result;
}

std::string slashHead(const std::string &value) {
    const auto slash = value.find('/');
    return trimUtf8(value.substr(0, slash));
}

std::string slashTail(const std::string &value) {
    const auto slash = value.find('/');
    if (slash == std::string::npos) return {};
    return trimUtf8(value.substr(slash + 1));
}

void appendEscaped(std::string &out, const std::string &value) {
    out += '"';
    for (unsigned char c : value) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    out += '"';
}

struct Picture {
    TagLib::ByteVector data;
    std::string mime;
    int type = 0;
};

std::vector<Picture> pictures(TagLib::Tag *tag, size_t maxBytes) {
    std::vector<Picture> result;
    if (tag == nullptr) return result;
    const auto list = tag->complexProperties("PICTURE");
    for (const auto &entry : list) {
        Picture picture;
        const auto dataIt = entry.find("data");
        if (dataIt == entry.end() || dataIt->second.type() != TagLib::Variant::ByteVector) continue;
        picture.data = dataIt->second.value<TagLib::ByteVector>();
        if (picture.data.isEmpty() || picture.data.size() > maxBytes) continue;
        const auto mimeIt = entry.find("mimeType");
        if (mimeIt != entry.end() && mimeIt->second.type() == TagLib::Variant::String) {
            picture.mime = trimUtf8(mimeIt->second.value<TagLib::String>().to8Bit(true));
        }
        const auto typeIt = entry.find("pictureType");
        if (typeIt != entry.end() && typeIt->second.type() == TagLib::Variant::Int) {
            picture.type = typeIt->second.value<int>();
        }
        if (picture.mime.empty()) {
            const auto &d = picture.data;
            if (d.size() >= 3 && static_cast<unsigned char>(d[0]) == 0xFF &&
                static_cast<unsigned char>(d[1]) == 0xD8) {
                picture.mime = "image/jpeg";
            } else if (d.size() >= 8 && static_cast<unsigned char>(d[0]) == 0x89 && d[1] == 'P' &&
                       d[2] == 'N' && d[3] == 'G') {
                picture.mime = "image/png";
            } else if (d.size() >= 12 && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P') {
                picture.mime = "image/webp";
            }
        }
        result.push_back(std::move(picture));
    }
    return result;
}

const Picture *pickCover(const std::vector<Picture> &list) {
    if (list.empty()) return nullptr;
    for (const auto &picture : list) {
        if (picture.type == 3) return &picture; // Front cover.
    }
    return &list.front();
}

std::string readAllLyrics(const TagLib::PropertyMap &map, size_t maxBytes) {
    std::string best;
    for (auto it = map.begin(); it != map.end(); ++it) {
        const std::string key = it->first.to8Bit(true);
        if (key != "LYRICS" && key.rfind("LYRICS:", 0) != 0) continue;
        const std::string candidate = longest(map, it->first.toCString(), maxBytes);
        if (candidate.size() > best.size()) best = candidate;
    }
    return best;
}

std::string readTagsJson(int fd, bool includeLyrics) {
    if (fd < 0) return {};
    const int ownedFd = dup(fd);
    if (ownedFd < 0) return {};
    // The FILE handle and the TagLib stream are scoped so the descriptor closes before return.
    std::string out;
    {
        TagLib::FileStream stream(ownedFd, true);
        if (!stream.isOpen()) return {};
        TagLib::FileRef ref(&stream, true);
        if (ref.isNull() || ref.file() == nullptr) return {};
        TagLib::Tag *tag = ref.tag();
        TagLib::AudioProperties *audio = ref.audioProperties();
        TagLib::PropertyMap map;
        if (tag != nullptr) map = tag->properties();

        const std::string trackRaw = first(map, "TRACKNUMBER", 64);
        const std::string discRaw = first(map, "DISCNUMBER", 64);
        std::string date = first(map, "DATE", 64);
        if (date.empty() && tag != nullptr) {
            const int year = static_cast<int>(tag->year());
            if (year > 0) date = std::to_string(year);
        }
        const std::string title = first(map, "TITLE", kMaxShortText);
        const std::string artist = first(map, "ARTIST", kMaxShortText);
        const std::string albumArtist = first(map, "ALBUMARTIST", kMaxShortText);
        const std::string album = first(map, "ALBUM", kMaxShortText);
        const std::string genre = first(map, "GENRE", kMaxShortText);
        const std::string composer = first(map, "COMPOSER", kMaxShortText);
        const std::string lyricist = first(map, "LYRICIST", kMaxShortText);
        const std::string comment = first(map, "COMMENT", kMaxComment);
        const std::string allLyrics = readAllLyrics(map, kMaxLyrics);
        const bool hasLyrics = !allLyrics.empty();
        const std::string lyrics = includeLyrics ? allLyrics : std::string();
        const std::string isrc = first(map, "ISRC", 64);
        const std::string bpm = first(map, "BPM", 32);

        const auto coverList = pictures(tag, kMaxArtworkBytes);
        const Picture *cover = pickCover(coverList);

        auto track = leadingInt(trackRaw);
        auto trackTotal = leadingInt(first(map, "TRACKTOTAL", 32));
        if (track <= 0) track = leadingInt(slashHead(trackRaw));
        if (track <= 0 && tag != nullptr) track = static_cast<int>(tag->track());
        if (trackTotal <= 0) trackTotal = leadingInt(slashTail(trackRaw));
        auto disc = leadingInt(slashHead(discRaw));
        auto discTotal = leadingInt(first(map, "DISCTOTAL", 32));
        if (discTotal <= 0) discTotal = leadingInt(slashTail(discRaw));
        const int year = leadingInt(date.size() >= 4 ? date : std::string());

        out.reserve(1024 + lyrics.size());
        out += '{';
        auto field = [&out](const char *name, const std::string &value, bool comma) {
            out += '"';
            out += name;
            out += "\":";
            appendEscaped(out, value);
            if (comma) out += ',';
        };
        field("title", title, true);
        field("artist", artist, true);
        field("albumArtist", albumArtist, true);
        field("album", album, true);
        field("genre", genre, true);
        field("composer", composer, true);
        field("lyricist", lyricist, true);
        field("comment", comment, true);
        field("lyrics", lyrics, true);
        out += "\"hasLyrics\":";
        out += hasLyrics ? "true" : "false";
        out += ',';
        field("isrc", isrc, true);
        field("bpm", bpm, true);
        field("date", date, true);
        field("trackNumber", std::to_string(track), true);
        field("trackTotal", std::to_string(trackTotal), true);
        field("discNumber", std::to_string(disc), true);
        field("discTotal", std::to_string(discTotal), true);
        field("year", std::to_string(year), true);
        out += "\"hasArtwork\":";
        out += cover != nullptr ? "true" : "false";
        out += ',';
        field("artworkMime", cover != nullptr ? cover->mime : std::string(), true);
        field("artworkSize", std::to_string(cover != nullptr ? cover->data.size() : 0), true);
        out += "\"durationMs\":";
        out += std::to_string(audio != nullptr ? audio->lengthInMilliseconds() : 0);
        out += ",\"bitrateKbps\":";
        out += std::to_string(audio != nullptr ? audio->bitrate() : 0);
        out += ",\"sampleRateHz\":";
        out += std::to_string(audio != nullptr ? audio->sampleRate() : 0);
        out += ",\"channels\":";
        out += std::to_string(audio != nullptr ? audio->channels() : 0);
        out += '}';
    }
    return out;
}

std::vector<unsigned char> readArtworkBytes(int fd, int maxBytes) {
    if (fd < 0 || maxBytes <= 0) return {};
    const int limit = std::min(maxBytes, kMaxArtworkBytes);
    const int ownedFd = dup(fd);
    if (ownedFd < 0) return {};
    TagLib::FileStream stream(ownedFd, true);
    if (!stream.isOpen()) return {};
    TagLib::FileRef ref(&stream, false);
    if (ref.isNull()) return {};
    const auto list = pictures(ref.tag(), static_cast<size_t>(limit));
    const Picture *cover = pickCover(list);
    if (cover == nullptr) return {};
    const auto *begin = reinterpret_cast<const unsigned char *>(cover->data.data());
    return std::vector<unsigned char>(begin, begin + cover->data.size());
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_kyant_backdrop_catalog_tags_TagLibNative_nativeReadTags(
    JNIEnv *env, jobject, jint fd, jboolean includeLyrics) {
    try {
        const std::string json = readTagsJson(static_cast<int>(fd), includeLyrics == JNI_TRUE);
        if (json.empty()) return nullptr;
        return env->NewStringUTF(json.c_str());
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_kyant_backdrop_catalog_tags_TagLibNative_nativeReadArtwork(
    JNIEnv *env, jobject, jint fd, jint maxBytes) {
    try {
        const auto bytes = readArtworkBytes(static_cast<int>(fd), static_cast<int>(maxBytes));
        if (bytes.empty()) return nullptr;
        auto array = env->NewByteArray(static_cast<jsize>(bytes.size()));
        if (array == nullptr) return nullptr;
        env->SetByteArrayRegion(
            array, 0, static_cast<jsize>(bytes.size()), reinterpret_cast<const jbyte *>(bytes.data()));
        return array;
    } catch (...) {
        return nullptr;
    }
}
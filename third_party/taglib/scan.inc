
// Melox extension to Kyant0/taglib. Borrow the Java descriptor and own only the duplicate.
extern "C" JNIEXPORT jobject JNICALL
Java_com_melox_player_data_library_ScanMetadata_read(JNIEnv *env, jobject, jint fd, jint style, jobjectArray properties) {
    std::unique_ptr<char, decltype(&free)> path(getRealPathFromFd(fd), free);
    if (!path) return nullptr;
    const int owned = dup(fd);
    if (owned < 0) return nullptr;
    TagLib::FileStream stream(owned, true);
    if (!stream.isOpen()) {
        close(owned);
        return nullptr;
    }
    const TagLibExt::FileRef file(path.get(), &stream, true,
        static_cast<TagLib::AudioProperties::ReadStyle>(style));
    if (file.isNull()) return nullptr;
    jobject audio = getAudioProperties(env, file);
    if (env->ExceptionCheck()) return nullptr;
    env->SetObjectArrayElement(properties, 0, audio);
    if (env->ExceptionCheck()) return nullptr;
    return getPropertyMap(env, file);
}

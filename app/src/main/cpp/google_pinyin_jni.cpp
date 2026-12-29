// TV-IME adapter for Apache-licensed Google AOSP PinyinIME.
#include <jni.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <vector>
#include "pinyinime.h"
using namespace ime_pinyin;
namespace {
std::mutex decoder_mutex;
bool opened=false;
std::string from_java(JNIEnv* env,jstring str){
 if(!str)return {};
 const char* p=env->GetStringUTFChars(str,nullptr);if(!p)return {};
 std::string value(p);env->ReleaseStringUTFChars(str,p);return value;
}
std::string query_str(JNIEnv* env,jstring str){
 auto q=from_java(env,str);if(q.empty()||q.find_first_not_of("abcdefghijklmnopqrstuvwxyz")!=std::string::npos)return {};
 if(q.size()>39)q.resize(39);return q;
}
std::u16string candidate(size_t id){
 char16 buffer[80]={};if(!im_get_candidate(id,buffer,80))return {};
 std::u16string value;for(size_t i=0;i<80 && buffer[i];++i)value.push_back(buffer[i]);return value;
}
jstring java_string(JNIEnv* env,const std::u16string& s){
 return env->NewString(reinterpret_cast<const jchar*>(s.data()),static_cast<jsize>(s.size()));
}
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_tv_ime_GooglePinyinDecoder_nativeOpen(JNIEnv* env,jobject,jstring sys,jstring usr){
 std::lock_guard<std::mutex> lock(decoder_mutex);
 if(opened){im_close_decoder();opened=false;}
 auto system=from_java(env,sys),user=from_java(env,usr);
 if(system.empty()||user.empty())return JNI_FALSE;
 opened=im_open_decoder(system.c_str(),user.c_str());
 return opened?JNI_TRUE:JNI_FALSE;
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_tv_ime_GooglePinyinDecoder_nativeQuery(JNIEnv* env,jobject,jstring input,jint limit){
 std::lock_guard<std::mutex> lock(decoder_mutex);
 auto q=query_str(env,input);std::vector<std::u16string> rows;
 if(opened&&!q.empty()){
  im_reset_search();size_t count=im_search(q.c_str(),q.size());
  if(count){
   const uint16* starts=nullptr;size_t syllables=im_get_spl_start_pos(starts),decoded=0;im_get_sps_str(&decoded);
   if(starts&&syllables&&decoded>0&&decoded<=q.size()){
    std::string formatted;
    for(size_t i=0;i<syllables;i++){
     if(starts[i+1]<=starts[i]||starts[i+1]>decoded){formatted.clear();break;}
     if(!formatted.empty())formatted+='\'';formatted+=q.substr(starts[i],starts[i+1]-starts[i]);
    }
    if(!formatted.empty()){
     rows.emplace_back(formatted.begin(),formatted.end());
     for(size_t id=0;id<std::min(count,static_cast<size_t>(std::max(0,std::min(128,limit))));++id){
      auto word=candidate(id);if(word.empty()||word.size()>syllables)continue;
      size_t consumed=id==0?decoded:starts[word.size()];if(!consumed||consumed>q.size())continue;
      auto prefix=std::to_string(consumed)+"\t"+std::to_string(id)+"\t";
      std::u16string row(prefix.begin(),prefix.end());row+=word;rows.push_back(std::move(row));
     }
    }
   }
  }
 }
 jclass cls=env->FindClass("java/lang/String");
 jobjectArray out=env->NewObjectArray(static_cast<jsize>(rows.size()),cls,nullptr);
 for(size_t i=0;i<rows.size();++i){jstring row=java_string(env,rows[i]);env->SetObjectArrayElement(out,static_cast<jsize>(i),row);env->DeleteLocalRef(row);}
 env->DeleteLocalRef(cls);return out;
}
extern "C" JNIEXPORT void JNICALL Java_com_tv_ime_GooglePinyinDecoder_nativeLearn(JNIEnv* env,jobject,jstring input,jint id,jstring expected){
 std::lock_guard<std::mutex> lock(decoder_mutex);auto q=query_str(env,input);
 if(!opened||q.empty()||id<0||!expected)return;
 im_reset_search();size_t count=im_search(q.c_str(),q.size());
 if(static_cast<size_t>(id)>=count)return;
 auto word=candidate(id);const jchar* chars=env->GetStringChars(expected,nullptr);if(!chars)return;
 bool match=word.size()==static_cast<size_t>(env->GetStringLength(expected))&&std::equal(word.begin(),word.end(),chars);
 env->ReleaseStringChars(expected,chars);
 if(match){im_choose(id);im_flush_cache();}
}
extern "C" JNIEXPORT void JNICALL Java_com_tv_ime_GooglePinyinDecoder_nativeClose(JNIEnv*,jobject){
 std::lock_guard<std::mutex> lock(decoder_mutex);if(opened){im_close_decoder();opened=false;}
}

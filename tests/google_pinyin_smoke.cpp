#include "pinyinime.h"
#include <cstdio>
#include <cstring>
#include <string>
#include <codecvt>
#include <locale>
using namespace ime_pinyin;
int main(int argc,char** argv) {
 if(argc<3||!im_open_decoder(argv[1],argv[2]))return 1;
 struct Test { const char* py; const char* expected; };
 Test cases[]={{"nihao","你好"},{"woaini","我爱你"},{"jintiantianqihenhao","今天天气很好"},{"shenyeshitang","深夜食堂"},{"wm","我们"},{"zhongguo","中国"}};
 std::wstring_convert<std::codecvt_utf8_utf16<char16_t>,char16_t> cv;
 for(auto t:cases){
  im_reset_search();size_t n=im_search(t.py,strlen(t.py));
  if(!n)return 2;
  char16 buf[80]={};if(!im_get_candidate(0,buf,80))return 3;
  std::u16string word;for(auto c:buf){if(!c)break;word.push_back(c);}
  auto text=cv.to_bytes(word);printf("%s => %s\n",t.py,text.c_str());
  if(text!=t.expected)return 4;
  const uint16* starts=nullptr;size_t count=im_get_spl_start_pos(starts);
  if(!starts||count!=word.size()||starts[count]!=strlen(t.py))return 5;
 }
 im_close_decoder();return 0;
}

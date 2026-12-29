package com.tv.ime;
import java.util.Arrays;
public class GooglePinyinDecoder {
    private native boolean nativeOpen(String system,String user);
    private native String[] nativeQuery(String input,int limit);
    private native void nativeLearn(String input,int id,String text);
    private native void nativeClose();
    public static void main(String[] args) {
        System.load(args[0]);
        GooglePinyinDecoder x=new GooglePinyinDecoder();
        if(!x.nativeOpen(args[1],args[2])) throw new AssertionError("nativeOpen failed");
        String[] s=x.nativeQuery("jintiantianqihenhao",50);
        if(s.length<2||!s[1].equals("19\t0\t今天天气很好")) throw new AssertionError(Arrays.toString(s));
        String[] a=x.nativeQuery("wm",50);
        if(a.length<2||!a[1].equals("2\t0\t我们")) throw new AssertionError(Arrays.toString(a));
        String[] b=x.nativeQuery("nihao",50);
        if(Arrays.stream(b).noneMatch(v->v.startsWith("2\t")&&v.endsWith("\t你"))) throw new AssertionError(Arrays.toString(b));
        x.nativeLearn("wm",0,"我们");
        x.nativeClose();
        System.out.println("JNI full sentence, initials, partial consumption, and selection all pass");
    }
}

package android.os
object SystemClock { var now=100000L; fun elapsedRealtime()=now }
class Bundle { private val data=mutableMapOf<String,CharSequence>(); fun putCharSequence(k:String,v:CharSequence){data[k]=v};fun getCharSequence(k:String)=data[k] }

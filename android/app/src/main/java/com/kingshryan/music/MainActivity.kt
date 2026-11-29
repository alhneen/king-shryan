package com.kingshryan.music

import android.Manifest
import android.app.*
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*
import org.json.*
import java.net.URL
import kotlin.concurrent.thread

data class Track(val id:String,val title:String,val artist:String,val url:String="",val uri:Uri?=null)
class MainActivity:Activity(){
 private val bg=Color.rgb(10,10,10);private val gold=Color.rgb(218,181,91);private val card=Color.rgb(29,28,25)
 private val handler=Handler(Looper.getMainLooper());private var mp:MediaPlayer?=null
 private var library=mutableListOf<Track>();private var phone=mutableListOf<Track>();private var shown=mutableListOf<Track>()
 private val favorites=mutableSetOf<String>();private val lists=linkedMapOf<String,MutableSet<String>>()
 private var current:Track?=null;private var tab="home";private var shuffle=false;private var repeat=false
 private lateinit var body:LinearLayout;private lateinit var title:TextView;private lateinit var time:TextView;private lateinit var seek:SeekBar;private lateinit var play:Button;private lateinit var progress:ProgressBar
 private val ticker=object:Runnable{override fun run(){val p=mp;if(p!=null&&p.isPlaying){seek.progress=p.currentPosition;time.text=clock(p.currentPosition)+" / "+clock(p.duration);handler.postDelayed(this,500)}}}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=bg;window.navigationBarColor=bg
  val prefs=getPreferences(0);favorites.addAll(prefs.getStringSet("fav",emptySet())?:emptySet());restoreLists();shell();show("home");loadLibrary()}
 private fun shell(){
  val root=LinearLayout(this).apply{orientation=1;setBackgroundColor(bg);setPadding(dp(14),dp(12),dp(14),dp(8));layoutDirection=View.LAYOUT_DIRECTION_RTL}
  root.addView(txt("♛ KING SHRYAN",25,gold,true).apply{gravity=Gravity.CENTER});root.addView(txt("شريان الملك · مكتبتك الموسيقية",13,Color.LTGRAY).apply{gravity=Gravity.CENTER})
  val nav=LinearLayout(this).apply{orientation=0};listOf("الرئيسية" to "home","المكتبة" to "library","الهاتف" to "phone","المفضلة" to "fav","قوائمي" to "lists").forEach{pair->nav.addView(Button(this).apply{text=pair.first;textSize=10f;isAllCaps=false;setTextColor(gold);setBackgroundColor(card);setOnClickListener{show(pair.second)}},LinearLayout.LayoutParams(0,dp(44),1f))};root.addView(nav)
  progress=ProgressBar(this).apply{visibility=View.GONE};root.addView(progress);val scroll=ScrollView(this);body=LinearLayout(this).apply{orientation=1;setPadding(0,dp(12),0,dp(12))};scroll.addView(body);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root.addView(playerPanel());setContentView(root)
 }
 private fun playerPanel():View{
  val box=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));setBackgroundColor(card)}
  title=txt("اختر أغنية للبدء",14,gold,true);time=txt("0:00 / 0:00",11,Color.LTGRAY);box.addView(title);box.addView(time)
  seek=SeekBar(this).apply{max=1000;progressTintList=android.content.res.ColorStateList.valueOf(gold);thumbTintList=android.content.res.ColorStateList.valueOf(gold);setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onStartTrackingTouch(s:SeekBar?){};override fun onProgressChanged(s:SeekBar?,v:Int,u:Boolean){};override fun onStopTrackingTouch(s:SeekBar?){val p=mp;if(p!=null&&p.duration>0)p.seekTo((s!!.progress/1000f*p.duration).toInt())}})};box.addView(seek)
  val row=LinearLayout(this).apply{gravity=Gravity.CENTER}
  fun control(label:String,action:()->Unit)=Button(this).apply{text=label;isAllCaps=false;setTextColor(gold);setBackgroundColor(card);setOnClickListener{action()}}
  row.addView(control("خلط"){shuffle=!shuffle;toast(if(shuffle)"الخلط مفعّل" else "الخلط متوقف")});row.addView(control("السابق"){adj(-1)});play=control("▶"){toggle()};row.addView(play);row.addView(control("التالي"){adj(1)});row.addView(control("تكرار"){repeat=!repeat;toast(if(repeat)"التكرار مفعّل" else "التكرار متوقف")});box.addView(row);return box
 }
 private fun show(which:String){tab=which;body.removeAllViews();when(which){
  "home"->{body.addView(txt("مرحباً بك في عالم شريان الملك",20,gold,true));body.addView(txt("تجربة موسيقية أصلية على أندرويد",14,Color.LTGRAY));action("♛ مكتبة شريان الملك","library");action("♫ أغاني الهاتف","phone");action("♡ المفضلة","fav");action("☷ قوائم التشغيل","lists")}
  "library"->render(library,"لا توجد أغاني في المكتبة");"phone"->{action("تحديث أغاني الهاتف"){readPhone()};render(phone,"اضغط تحديث لقراءة أغاني هاتفك");if(phone.isEmpty())readPhone()}
  "fav"->render((library+phone).distinctBy{it.id}.filter{favorites.contains(it.id)},"لا توجد أغاني مفضلة");"lists"->showLists()
 }}
 private fun action(label:String,run:()->Unit){body.addView(Button(this).apply{text=label;isAllCaps=false;textSize=16f;setTextColor(gold);setBackgroundColor(card);setOnClickListener{run()}},LinearLayout.LayoutParams(-1,dp(54)).apply{bottomMargin=dp(8)})}
 private fun action(label:String,which:String)=action(label){show(which)}
 private fun render(items:List<Track>,empty:String){shown=items.toMutableList();if(items.isEmpty()){body.addView(txt(empty,14,Color.LTGRAY));return};items.forEach{song->
  val row=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(card);setPadding(dp(6),dp(5),dp(4),dp(5))};val info=LinearLayout(this).apply{orientation=1};info.addView(txt(song.title,14,Color.WHITE,true));info.addView(txt(song.artist,11,Color.LTGRAY));row.addView(info,LinearLayout.LayoutParams(0,-2,1f))
  row.addView(Button(this).apply{text="▶";setTextColor(gold);setBackgroundColor(card);setOnClickListener{playSong(song)}})
  row.addView(Button(this).apply{text=if(favorites.contains(song.id))"♥" else "♡";setTextColor(gold);setBackgroundColor(card);setOnClickListener{if(!favorites.add(song.id))favorites.remove(song.id);getPreferences(0).edit().putStringSet("fav",favorites).apply();show(tab)}})
  row.addView(Button(this).apply{text="+";setTextColor(gold);setBackgroundColor(card);setOnClickListener{addToList(song)}});body.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(6)})
 }}
 private fun loadLibrary(){progress.visibility=View.VISIBLE;thread{try{val raw=URL("https://raw.githubusercontent.com/alhneen/king-shryan/main/catalog.json").openConnection().apply{connectTimeout=12000;readTimeout=12000}.getInputStream().bufferedReader().use{it.readText()};val arr=JSONObject(raw).optJSONArray("songs")?:JSONArray();val found=mutableListOf<Track>();for(i in 0 until arr.length()){val o=arr.getJSONObject(i);found.add(Track(o.optString("id"),o.optString("title","أغنية"),o.optString("artist","KING SHRYAN"),o.optString("url")))};runOnUiThread{library=found;progress.visibility=View.GONE;if(tab=="library")show("library")}}catch(e:Exception){runOnUiThread{progress.visibility=View.GONE;toast("تعذر تحميل المكتبة")}}}}
 private fun readPhone(){val permission=if(Build.VERSION.SDK_INT>=33)Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE;if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(permission),44);return};val result=mutableListOf<Track>();val collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
  try{contentResolver.query(collection,arrayOf(MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST),MediaStore.Audio.Media.IS_MUSIC+" != 0",null,MediaStore.Audio.Media.TITLE+" ASC")?.use{c->while(c.moveToNext()){val id=c.getLong(0);result.add(Track("local:"+id,c.getString(1)?:"بدون اسم",c.getString(2)?:"من الهاتف",uri=ContentUris.withAppendedId(collection,id)))}}}catch(e:Exception){};phone=result;if(tab=="phone")render(phone,"لم يتم العثور على أغاني")}
 override fun onRequestPermissionsResult(code:Int,p:Array<out String>,r:IntArray){super.onRequestPermissionsResult(code,p,r);if(code==44){if(r.firstOrNull()==PackageManager.PERMISSION_GRANTED)readPhone()else toast("اسمح بالوصول إلى ملفات الصوت")}}
 private fun playSong(song:Track){release();current=song;title.text=song.title;time.text="جارٍ التحميل";play.text="…";try{val player=MediaPlayer();mp=player;player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());if(song.uri!=null)player.setDataSource(this,song.uri)else player.setDataSource(song.url)
  player.setOnPreparedListener{it.start();seek.max=it.duration.coerceAtLeast(1);play.text="Ⅱ";time.text="0:00 / "+clock(it.duration);handler.removeCallbacks(ticker);handler.post(ticker)};player.setOnCompletionListener{if(repeat)playSong(song)else adj(1)};player.setOnErrorListener{_,_,_->play.text="▶";toast("تعذر تشغيل الأغنية");true};player.prepareAsync()
 }catch(e:Exception){play.text="▶";toast("تعذر فتح الأغنية")}}
 private fun toggle(){val p=mp;if(p==null){current?.let{playSong(it)};return};try{if(p.isPlaying){p.pause();play.text="▶"}else{p.start();play.text="Ⅱ";handler.post(ticker)}}catch(e:Exception){}}
 private fun adj(direction:Int){if(shown.isEmpty())return;val old=shown.indexOfFirst{it.id==current?.id};val index=if(shuffle&&shown.size>1)shown.indices.filter{it!=old}.random()else(old+direction+shown.size)%shown.size;playSong(shown[index])}
 private fun release(){handler.removeCallbacks(ticker);try{mp?.release()}catch(e:Exception){};mp=null}
 private fun showLists(){body.addView(Button(this).apply{text="＋ إنشاء قائمة تشغيل";setOnClickListener{val input=EditText(this@MainActivity);AlertDialog.Builder(this@MainActivity).setTitle("اسم القائمة").setView(input).setPositiveButton("إنشاء"){_,_->val name=input.text.toString().trim();if(name.isNotEmpty()){lists[name]=mutableSetOf();saveLists();show("lists")}}.setNegativeButton("إلغاء",null).show()}});if(lists.isEmpty())body.addView(txt("لم تنشئ قوائم بعد",14,Color.LTGRAY));lists.forEach{entry->body.addView(Button(this).apply{text=entry.key+" ("+entry.value.size+")";isAllCaps=false;setOnClickListener{render((library+phone).distinctBy{it.id}.filter{entry.value.contains(it.id)},"القائمة فارغة")};setOnLongClickListener{AlertDialog.Builder(this@MainActivity).setMessage("حذف القائمة؟").setPositiveButton("حذف"){_,_->lists.remove(entry.key);saveLists();show("lists")}.setNegativeButton("إلغاء",null).show();true}})}}
 private fun addToList(song:Track){if(lists.isEmpty()){toast("أنشئ قائمة أولاً");show("lists");return};val names=lists.keys.toTypedArray();AlertDialog.Builder(this).setTitle("إضافة إلى قائمة").setItems(names){_,i->lists[names[i]]?.add(song.id);saveLists();toast("تمت الإضافة")}.show()}
 private fun saveLists(){val o=JSONObject();lists.forEach{(n,ids)->o.put(n,JSONArray(ids.toList()))};getPreferences(0).edit().putString("lists",o.toString()).apply()}
 private fun restoreLists(){try{val o=JSONObject(getPreferences(0).getString("lists","{}")?:"{}");val it=o.keys();while(it.hasNext()){val n=it.next();val a=o.getJSONArray(n);val s=mutableSetOf<String>();for(i in 0 until a.length())s.add(a.getString(i));lists[n]=s}}catch(e:Exception){}}
 private fun txt(s:String,size:Int,color:Int,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(typeface,android.graphics.Typeface.BOLD);setPadding(dp(3),dp(5),dp(3),dp(5))}
 private fun clock(ms:Int)=String.format("%d:%02d",ms/60000,(ms/1000)%60);private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt();private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
 override fun onDestroy(){release();super.onDestroy()}
}

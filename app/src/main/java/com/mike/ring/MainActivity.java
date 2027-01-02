package com.mike.ring;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.*;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    static final String[] CLASS_TYPES={"BodyCombat","BodyPump","Yoga","Pilates","Circuits","Boxercise","Gym Cardio","Seniors Fitness","Strength Training","Kettlebells","TRX / Suspension","FitXR / VR","Walking","Running","Cycling","Swimming","Other / custom"};
    static final String[] MODES={"Off","Teaching","Practice","Participating"};
    static final String[] THEME_NAMES={"Midnight","Arctic Light","AMOLED Black","Ocean Blue","Forest","Purple Fusion"};
    static final String[] METRIC_NAMES={"Heart rate","Blood oxygen (hourly low)","Blood oxygen (hourly high)","HRV proxy","Stress index","Skin temperature","Steps","Distance","Actual sleep","Recorded sleep","Light sleep","Deep sleep","REM sleep","Awake"};
    static final String[] METRICS={"heart","oxygen","oxygen_max","hrv","stress","temperature","steps","distance","sleep","recorded","light","deep","rem","awake"};
    static final String[] UNITS={"bpm","%","%","index","index","°C","steps","m","min","min","min","min","min","min"};
    final Handler h=new Handler(Looper.getMainLooper());RingStore store;RingService service;SharedPreferences prefs;boolean bound,rendered,starting,active,updaterStarted;int tab,theme,base,panel,panel2,ink,muted,accent,line,green,red,selectedMetric=0,period=1,selectedSource=0;long graphEnd=0; int lastVersion=-1,lastCompletedRevision=Integer.MIN_VALUE; LocalDate lastWorkoutDate;
    LinearLayout root,content,nav,header,deviceList,capList,sessionHistory,todayWorkouts;ScrollView scroll;
    TextView status,battery,sync,live,clock,sessionLabel,stats,chartDetail,sleepDetail,sleepAvg,guidePreview,guideComparison,classPulseStatus,todayWorkoutSummary;ChartView chart;
    TextView[] navLabels=new TextView[5];Map<String,TextView> dashboard=new LinkedHashMap<>();Map<String,TextView> captions=new LinkedHashMap<>();
    Spinner classType,classMode,historyFilter;EditText custom;String currentClass="",currentMode="Off",currentDetail="";
    int backupAction=0;boolean hcPending=false;String historyClass="All classes";
    final ServiceConnection connection=new ServiceConnection(){public void onServiceConnected(ComponentName n,IBinder b){service=((RingService.LocalBinder)b).get();bound=true;starting=false;lastVersion=-1;refresh(true);}public void onServiceDisconnected(ComponentName n){service=null;bound=false;refresh(true);}};
    @Override public void onCreate(Bundle saved){super.onCreate(saved);store=new RingStore(this);prefs=store.prefs;theme=prefs.getInt("theme",0);currentClass=prefs.getString("lastClass","BodyCombat");currentMode=prefs.getString("lastMode","Off");currentDetail=prefs.getString("lastDetail","");colors();setup();if(hasBluetooth()){startRing();askNotifications();}else requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT},10);handleIntent(getIntent());}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleIntent(intent);}
    void handleIntent(Intent i){if(i!=null&&("android.health.connect.action.SHOW_PERMISSIONS_RATIONALE".equals(i.getAction())||"android.intent.action.VIEW_PERMISSION_USAGE".equals(i.getAction())))new AlertDialog.Builder(this).setTitle("Health Connect privacy").setMessage("Smart Ring Studio reads only the health types you approve. Readings stay in your local database, kept separate from ring readings. You may revoke access in Health Connect at any time. No health readings are uploaded automatically.").setPositiveButton("OK",null).show();}
    @Override protected void onStart(){super.onStart();active=true;h.post(tick);}
    @Override protected void onStop(){active=false;h.removeCallbacks(tick);super.onStop();}
    @Override protected void onResume(){super.onResume();if(hasBluetooth()&&service==null)startRing();if(!updaterStarted&&prefs.getBoolean("autoUpdate",true)){updaterStarted=true;h.postDelayed(()->checkUpdates(false),2000);}}
    @Override protected void onDestroy(){active=false;h.removeCallbacksAndMessages(null);if(bound||starting)try{unbindService(connection);}catch(Exception ignored){}store.close();super.onDestroy();}
    final Runnable tick=new Runnable(){public void run(){if(!active)return;refresh(false);h.postDelayed(this,1000);}};
    boolean hasBluetooth(){return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;}
    void askNotifications(){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("notificationAsked",false)){prefs.edit().putBoolean("notificationAsked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);}}
    void startRing(){if(starting||bound)return;starting=true;Intent i=new Intent(this,RingService.class);try{startForegroundService(i);if(!bindService(i,connection,BIND_AUTO_CREATE))starting=false;}catch(Exception e){starting=false;toast("Could not start Bluetooth service: "+e.getMessage());}}
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] result){super.onRequestPermissionsResult(req,p,result);if(req==10&&hasBluetooth()){startRing();askNotifications();}if(req==50)importHealth();}
    void withRing(Consumer<RingService> fn){if(service!=null)fn.accept(service);else{if(!hasBluetooth())requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT},10);else startRing();toast("Bluetooth service starting. Try again.");}}
    static String date(long t,String pattern){return new SimpleDateFormat(pattern,Locale.UK).format(new Date(t));}
    static String number(double v){return Math.abs(v-Math.rint(v))<0.001?String.format(Locale.UK,"%,.0f",v):String.format(Locale.UK,"%,.1f",v);}
    static String duration(long ms){long m=Math.max(0,ms/60000);return (m/60)+"h "+(m%60)+"m";}
    static String timer(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.UK,"%02d:%02d:%02d",s/3600,s/60%60,s%60);}
    int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}
    void colors(){int[][] palettes={{0xff0b1421,0xff142335,0xff213a4b,0xffeaf3f9,0xffaabed0,0xff58dfc4,0xff304457},{0xffedf3f8,0xffffffff,0xffdeebf4,0xff163044,0xff4c6476,0xff086e79,0xffccdce8},{0xff000000,0xff151515,0xff232323,0xfff1f4f5,0xffb1b7ba,0xffa3e879,0xff363636},{0xff0a2340,0xff153957,0xff224a70,0xffe6f5ff,0xffadcbde,0xff6be1ff,0xff335c7b},{0xff10271d,0xff1d3b2b,0xff28513d,0xffe7f4ec,0xffa9c8b2,0xffb0e98c,0xff3d5e46},{0xff21172e,0xff352345,0xff49345b,0xfff1e8fc,0xffc2b1d5,0xffd1aeff,0xff624a78}};int[] c=palettes[Math.max(0,Math.min(5,theme))];base=c[0];panel=c[1];panel2=c[2];ink=c[3];muted=c[4];accent=c[5];line=c[6];green=theme==1?0xff227a55:0xff83e3aa;red=theme==1?0xffae293b:0xffff98a5;}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);return v;}
    TextView bold(String s,int size,int color){TextView v=text(s,size,color);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void gap(LinearLayout l,int dp){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,this.dp(dp)));}
    void label(LinearLayout l,String s){TextView t=bold(s,13,muted);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(10);p.bottomMargin=dp(5);l.addView(t,p);}
    LinearLayout card(LinearLayout parent){LinearLayout c=col();c.setPadding(dp(14),dp(14),dp(14),dp(14));c.setBackground(shape(panel,20));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);parent.addView(c,p);return c;}
    void title(LinearLayout p,String s){p.addView(bold(s,17,ink));gap(p,8);}
    void note(LinearLayout p,String s){TextView t=text(s,13,muted);t.setLineSpacing(dp(3),1f);p.addView(t);gap(p,6);}
    TextView button(LinearLayout p,String s,Runnable fn,boolean primary){TextView t=bold(s,14,primary?(theme==1?Color.WHITE:base):accent);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(44));t.setPadding(dp(12),dp(9),dp(12),dp(9));t.setBackground(shape(primary?accent:panel2,13));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(7);p.addView(t,lp);t.setOnClickListener(v->fn.run());t.setFocusable(true);return t;}
    void dual(LinearLayout l,String a,Runnable ar,String b,Runnable br){LinearLayout r=row();l.addView(r);LinearLayout c=col(),d=col();r.addView(c,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(0,-2,1);q.leftMargin=dp(8);r.addView(d,q);button(c,a,ar,true);button(d,b,br,false);}
    Spinner spinner(LinearLayout l,String[] values,int selected,Consumer<Integer> change){
        Spinner s=new Spinner(this);s.setBackground(shape(panel2,10));ArrayAdapter<String> a=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,values){@Override public View getView(int pos,View v,android.view.ViewGroup parent){TextView t=(TextView)super.getView(pos,v,parent);t.setTextColor(ink);t.setPadding(dp(12),dp(10),dp(12),dp(10));return t;}@Override public View getDropDownView(int pos,View v,android.view.ViewGroup parent){TextView t=(TextView)super.getDropDownView(pos,v,parent);t.setTextColor(ink);t.setBackgroundColor(panel);return t;}};a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(Math.max(0,Math.min(values.length-1,selected)));s.setMinimumHeight(dp(44));l.addView(s,new LinearLayout.LayoutParams(-1,-2));s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){change.accept(pos);}});return s;
    }
    EditText input(LinearLayout l,String hint,String value){EditText e=new EditText(this);e.setTextColor(ink);e.setHintTextColor(muted);e.setTextSize(15);e.setSingleLine(true);e.setHint(hint);e.setText(value);e.setBackground(shape(panel2,10));e.setPadding(dp(12),dp(10),dp(12),dp(10));l.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;}
    void setup(){
        getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);getWindow().getDecorView().setSystemUiVisibility(theme==1?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        root=col();root.setBackgroundColor(base);setContentView(root);root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets z=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(z.left,z.top,z.right,z.bottom);return i;});root.requestApplyInsets();
        header=col();header.setPadding(dp(16),dp(9),dp(16),dp(12));root.addView(header);
        LinearLayout hr=row();header.addView(hr);TextView brand=bold("Smart Ring Studio",23,ink);hr.addView(brand,new LinearLayout.LayoutParams(0,-2,1));TextView ver=text("V"+BuildConfig.VERSION_NAME,11,accent);ver.setPadding(dp(8),dp(5),dp(8),dp(5));ver.setBackground(shape(panel2,9));hr.addView(ver);
        gap(header,5);LinearLayout info=row();header.addView(info);status=bold("○ Not connected",12,muted);info.addView(status,new LinearLayout.LayoutParams(0,-2,1));battery=bold("— %",13,accent);info.addView(battery);
        scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));content=col();content.setPadding(dp(14),dp(4),dp(14),dp(16));scroll.addView(content);
        nav=row();nav.setBackgroundColor(panel);root.addView(nav);String[] labels={"Today","Sleep","Health","Classes","More"},icons={"◉","☾","♥","◷","≡"};for(int j=0;j<labels.length;j++){final int k=j;TextView t=bold(icons[j]+"\n"+labels[j],13,muted);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(8),0,dp(8));nav.addView(t,new LinearLayout.LayoutParams(0,-2,1));navLabels[j]=t;t.setOnClickListener(v->show(k));}show(tab);
    }
    void show(int i){
        if(tab==3&&classType!=null&&classMode!=null&&custom!=null){currentClass=String.valueOf(classType.getSelectedItem());currentMode=String.valueOf(classMode.getSelectedItem());currentDetail=custom.getText().toString();}
        tab=i;content.removeAllViews();dashboard.clear();captions.clear();chart=null;stats=null;chartDetail=null;sessionHistory=null;deviceList=null;capList=null;classType=null;classMode=null;custom=null;clock=null;sessionLabel=null;live=null;sync=null;sleepDetail=null;sleepAvg=null;guidePreview=null;guideComparison=null;todayWorkouts=null;todayWorkoutSummary=null;classPulseStatus=null;lastCompletedRevision=Integer.MIN_VALUE;lastWorkoutDate=null;
        for(int j=0;j<navLabels.length;j++)if(navLabels[j]!=null)navLabels[j].setTextColor(j==i?accent:muted);
        if(i==0)today();else if(i==1)sleep();else if(i==2)health();else if(i==3)classes();else settings();
        scroll.scrollTo(0,0);refresh(true);
    }
    void pageTitle(String s,String sub){content.addView(bold(s,28,ink));gap(content,4);if(!sub.isEmpty())note(content,sub);gap(content,8);}
    void tile(LinearLayout parent,String key,String name,String unit,int destination,int metric){
        LinearLayout c=card(parent);c.addView(bold(name,13,muted));gap(c,8);TextView v=bold("—",25,ink), n=text(unit,12,muted);c.addView(v);gap(c,5);c.addView(n);dashboard.put(key,v);captions.put(key,n);c.setOnClickListener(w->{selectedMetric=metric;selectedSource=0;show(destination);});
    }
    void today(){
        pageTitle("Today",date(System.currentTimeMillis(),"EEEE, d MMMM"));
        LinearLayout hero=card(content);title(hero,"Your ring at a glance");sync=text("Connect your R10 to sync",13,muted);hero.addView(sync);dual(hero,"Sync all",()->withRing(RingService::syncAll),"Ring settings",()->show(4));button(hero,"Readings guide",this::guideIndex,false);
        LinearLayout workout=card(content);title(workout,"Today's workouts");
        sessionLabel=text("No class recording",14,muted);workout.addView(sessionLabel);
        gap(workout,9);todayWorkoutSummary=bold("",17,ink);workout.addView(todayWorkoutSummary);
        todayWorkouts=col();workout.addView(todayWorkouts);button(workout,"Open class recorder",()->show(3),true);
        LinearLayout r=row();r.setGravity(Gravity.TOP);content.addView(r);LinearLayout l=col(),rr=col();r.addView(l,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(10);r.addView(rr,lp);
        tile(l,"heart","♥ Heart rate","Latest stored reading",2,0);tile(rr,"sleep","☾ Actual sleep","Last recorded night",1,8);
        tile(l,"steps","Activity","Today's steps",2,6);tile(rr,"oxygen","Blood oxygen","Stored hourly low",2,1);
        tile(l,"hrv","HRV proxy","Ring variability index",2,3);tile(rr,"stress","Stress","Ring stress index",2,4);
        tile(l,"temperature","Skin temperature","Ring sensor",2,5);tile(rr,"distance","Distance","Today's metres",2,7);

        note(content,"Personal trends from your ring, not medical measurements. Empty values mean no compatible data was imported.");
    }
    void sleep(){
        if(selectedMetric<8)selectedMetric=8;
        pageTitle("Sleep","Review your nights and sleep stages.");LinearLayout c=card(content);title(c,"Last recorded night");sleepDetail=text("No sleep imported",16,ink);c.addView(sleepDetail);sleepAvg=text("",13,muted);gap(c,8);c.addView(sleepAvg);button(c,"Sync sleep",()->withRing(s->s.sync(0x27)),true);
        CheckBox exclude=new CheckBox(this);exclude.setTextColor(ink);exclude.setText("Exclude Friday and Saturday nights from sleep average");exclude.setChecked(prefs.getBoolean("excludeWeekend",false));c.addView(exclude);exclude.setOnCheckedChangeListener((v,b)->{prefs.edit().putBoolean("excludeWeekend",b).apply();refreshSleep();});
        LinearLayout trends=card(content);title(trends,"Sleep trends");String[] names={"Actual sleep","Recorded sleep","Light sleep","Deep sleep","REM sleep","Awake"};spinner(trends,names,Math.max(0,selectedMetric-8),p->{selectedMetric=8+p;refreshGraph();});addChart(trends,true);note(trends,"Actual sleep adds light, deep and REM stages. Recorded duration includes awake or uncertain periods. Stages are device estimates.");
    }
    void health(){
        pageTitle("Health","Your readings, history and live measurements.");
        LinearLayout measure=card(content);title(measure,"Live measurement");live=text("Not measuring",17,ink);measure.addView(live);dual(measure,"Heart rate",()->withRing(s->s.measure(1)),"Blood oxygen",()->withRing(s->s.measure(3)));button(measure,"Stop measurement",()->withRing(s->{if(s.session!=null)toast("Pause or finish the class first");else s.stopLive();}),false);note(measure,"A reading only appears after the ring returns a valid value. Motion and fit may affect results.");button(measure,"Readings guide",this::guideIndex,false);
        LinearLayout c=card(content);title(c,"History");spinner(c,METRIC_NAMES,selectedMetric,p->{selectedMetric=p;refreshGraph();});addChart(c,false);button(c,"Sync selected sensor",()->withRing(s->s.sync(commandFor(selectedMetric))),false);button(c,"Share selected readings CSV",this::shareMetric,false);
    }
    int commandFor(int metric){return metric==0?0x15:metric==1||metric==2?0x2a:metric==3?0x39:metric==4?0x37:metric==5?0x25:metric==6||metric==7?0x43:0x27;}
    void addChart(LinearLayout c,boolean sleepPage){
        label(c,"Data source");List<String> choices=store.sources();String[] display=choices.toArray(new String[0]);display[0]="Ring (stored)";display[1]="Ring (live)";selectedSource=Math.min(selectedSource,display.length-1);spinner(c,display,selectedSource,p->{selectedSource=p;refreshGraph();if(tab==1)refreshSleep();});
        label(c,"Time range");spinner(c,new String[]{"Day","Week","Month","Year"},period,p->{period=p;refreshGraph();});dual(c,"Choose date",()->{Calendar d=Calendar.getInstance();new DatePickerDialog(this,(v,y,m,day)->{Calendar t=Calendar.getInstance();t.clear();t.set(y,m,day,23,59,59);graphEnd=Math.min(t.getTimeInMillis(),System.currentTimeMillis());refreshGraph();},d.get(Calendar.YEAR),d.get(Calendar.MONTH),d.get(Calendar.DAY_OF_MONTH)).show();},"Today",()->{graphEnd=0;refreshGraph();});
        chart=new ChartView(this,accent,muted,line);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(210));lp.topMargin=dp(16);c.addView(chart,lp);
        stats=bold("",14,ink);c.addView(stats);gap(c,5);chartDetail=text("",12,muted);c.addView(chartDetail);
        gap(c,14);
        LinearLayout guidance=col();guidance.setPadding(dp(12),dp(12),dp(12),dp(12));guidance.setBackground(shape(panel2,14));c.addView(guidance);
        guidance.addView(bold("Understanding your readings",15,accent));gap(guidance,7);
        guidePreview=text("",14,ink);guidePreview.setLineSpacing(dp(3),1f);guidance.addView(guidePreview);gap(guidance,7);
        guideComparison=text("",12,muted);guideComparison.setLineSpacing(dp(3),1f);guidance.addView(guideComparison);
        button(c,"Meaning, trends & guidance",()->showGuide(METRICS[selectedMetric]),false);
    }
    String source(){List<String> choices=store.sources();return choices.get(Math.max(0,Math.min(selectedSource,choices.size()-1)));}
    int rangeDays(){return new int[]{1,7,30,365}[period];}
    long rangeEnd(){return graphEnd==0?System.currentTimeMillis():graphEnd;}
    long rangeStart(){LocalDate end=Instant.ofEpochMilli(rangeEnd()).atZone(ZoneId.systemDefault()).toLocalDate();return end.minusDays(rangeDays()-1L).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    List<RingProtocol.Point> selectedPoints(){return store.list(METRICS[selectedMetric],source(),rangeStart(),rangeEnd());}
    List<RingProtocol.Point> daily(List<RingProtocol.Point> raw){Map<LocalDate,Double> out=new TreeMap<>();for(RingProtocol.Point p:raw){LocalDate d=Instant.ofEpochMilli(p.time).atZone(ZoneId.systemDefault()).toLocalDate();out.merge(d,p.value,Double::sum);}List<RingProtocol.Point> pts=new ArrayList<>();for(Map.Entry<LocalDate,Double> e:out.entrySet())pts.add(new RingProtocol.Point(METRICS[selectedMetric],Math.min(rangeEnd(),RingProtocol.time(e.getKey(),720)),e.getValue(),source(),"Daily total"));return pts;}
    void refreshGraph(){
        if(chart==null||stats==null)return;if(tab==1&&selectedMetric<8)selectedMetric=8;
        List<RingProtocol.Point> raw=selectedPoints();boolean sum=selectedMetric==6||selectedMetric==7,bar=selectedMetric>=6;List<RingProtocol.Point> points=sum&&period!=0?daily(raw):raw;long gap=selectedMetric==0?300000L:selectedMetric==1||selectedMetric==2?3600000L:1800000L;
        chart.update(points,rangeStart(),rangeEnd(),UNITS[selectedMetric],gap,bar);
        if(points.isEmpty())stats.setText("No readings • sync or select another date");else{double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY,n=0;for(RingProtocol.Point p:points){lo=Math.min(lo,p.value);hi=Math.max(hi,p.value);n+=p.value;}if(sum)stats.setText("Total "+number(n)+" "+UNITS[selectedMetric]+"  •  Average "+number(n/points.size()));else if(selectedMetric>=8)stats.setText("Average "+duration((long)(n/points.size()*60000))+"  •  "+points.size()+" records");else stats.setText("Avg "+number(n/points.size())+"  •  Low "+number(lo)+"  •  High "+number(hi)+" "+UNITS[selectedMetric]);}
        chartDetail.setText((selectedMetric==1&&!source().equals("Ring")?"Blood oxygen (spot readings)":METRIC_NAMES[selectedMetric])+" • "+source()+" • "+date(rangeStart(),"d MMM yyyy")+" – "+date(rangeEnd(),"d MMM yyyy")+" • "+raw.size()+" readings. Tap the chart.");
        updateGuidance(raw);
    }
    void updateGuidance(List<RingProtocol.Point> raw){
        if(guidePreview==null||guideComparison==null)return;
        String key=METRICS[selectedMetric],src=source();
        ReadingGuide.Entry guide=ReadingGuide.get(key);
        guidePreview.setText(guide.meaning+"\n\n"+ReadingGuide.context(key,src,raw.size()));
        if(raw.isEmpty()){guideComparison.setText("");guideComparison.setVisibility(View.GONE);return;}
        ZoneId zone=ZoneId.systemDefault();
        long start=rangeStart(),previousStart=Instant.ofEpochMilli(start).atZone(zone).minusDays(rangeDays()).toInstant().toEpochMilli();
        List<RingProtocol.Point> old=store.list(key,src,previousStart,start-1);
        Double now=ReadingGuide.observed(key,raw),before=ReadingGuide.observed(key,old);
        if(now==null||before==null){guideComparison.setText("No previous matching date range with readings to compare.");guideComparison.setVisibility(View.VISIBLE);return;}
        String kind=ReadingGuide.total(key)?"Recorded total":"Recorded average";
        guideComparison.setText(kind+" · "+src+"\nSelected: "+guideValue(now)+" ("+raw.size()+" readings)\nPrevious "+rangeDays()+" days ("+date(previousStart,"d MMM")+" – "+date(start-1,"d MMM")+"): "+guideValue(before)+" ("+old.size()+" readings)\nDifferent recording coverage or a partial day can affect comparisons. Not a health rating.");
        guideComparison.setVisibility(View.VISIBLE);
    }
    String guideValue(double v){return selectedMetric>=8?duration(Math.round(v)*60000L):number(v)+" "+UNITS[selectedMetric];}
    ScrollView guideScroll(LinearLayout body){ScrollView sv=new ScrollView(this);sv.setFillViewport(false);sv.addView(body);return sv;}
    LinearLayout guideBody(){LinearLayout b=col();b.setBackgroundColor(panel);b.setPadding(dp(18),dp(16),dp(18),dp(18));return b;}
    void guideSection(LinearLayout b,String heading,String msg){gap(b,10);b.addView(bold(heading,15,accent));gap(b,5);TextView t=text(msg,14,ink);t.setLineSpacing(dp(4),1f);b.addView(t);}
    void guideLink(LinearLayout b,String heading,String url){button(b,heading+" ↗",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception x){toast("No browser available.");}},false);}
    void guideDialog(LinearLayout body){
        AlertDialog d=new AlertDialog.Builder(this).setView(guideScroll(body)).setPositiveButton("Close",null).create();
        d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);
        if(d.getWindow()!=null)d.getWindow().setBackgroundDrawable(shape(panel,20));

    }
    void showGuide(String key){
        ReadingGuide.Entry g=ReadingGuide.get(key);if(g==null)return;
        LinearLayout b=guideBody();b.addView(bold(g.title,23,ink));guideSection(b,"What it measures",g.meaning);
        guideSection(b,"Useful context",g.reference);
        guideSection(b,"How to read your trends",g.trend);
        guideSection(b,"Practical guidance",g.action);
        guideSection(b,"Limitations",g.limit);
        guideSection(b,"When to seek help",ReadingGuide.SAFETY);
        gap(b,8);title(b,"Learn more");guideLink(b,g.source,g.link);
        if(key.equals("class"))guideLink(b,"British Heart Foundation · Heart rate and exercise",ReadingGuide.HEART);
        if(Arrays.asList("sleep","recorded","light","deep","rem","awake").contains(key))guideLink(b,"AASM · Consumer sleep trackers",ReadingGuide.DEVICE);
        guideLink(b,"NHS inform · When to seek medical help",ReadingGuide.URGENT);
        guideDialog(b);
    }
    void guideIndex(){
        LinearLayout b=guideBody();b.addView(bold("Readings guide",23,ink));gap(b,8);note(b,"Explore each measurement, what affects it and how to interpret your own trends.");
        AlertDialog dialog=new AlertDialog.Builder(this).setView(guideScroll(b)).setPositiveButton("Close",null).create();
        title(b,"Health & activity");
        for(int i=0;i<METRICS.length;i++){if(i==8){gap(b,15);title(b,"Sleep");}final String key=METRICS[i];button(b,ReadingGuide.get(key).title,()->{dialog.dismiss();showGuide(key);},false);}
        gap(b,15);title(b,"Classes");button(b,"Understanding class readings",()->{dialog.dismiss();showGuide("class");},false);
        guideSection(b,"About your readings",ReadingGuide.SAFETY);guideLink(b,"NHS inform · When to seek medical help",ReadingGuide.URGENT);
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);if(dialog.getWindow()!=null)dialog.getWindow().setBackgroundDrawable(shape(panel,20));
    }
    void refreshSleep(){
        if(sleepDetail==null)return;String src=source();RingProtocol.Point p=store.latest("sleep",src);if(p==null){String prior=src.equals("Ring")?prefs.getString("sleepHistory",""):"";sleepDetail.setText(prior.isEmpty()?"No validated sleep history yet.": "Previous imported summary:\n"+prior);sleepAvg.setText("");return;}
        List<RingProtocol.Point> list=store.list("sleep",src,System.currentTimeMillis()-30L*86400000,System.currentTimeMillis());double sum=0;int n=0;for(RingProtocol.Point pt:list){DayOfWeek d=Instant.ofEpochMilli(pt.time).atZone(ZoneId.systemDefault()).getDayOfWeek();if(prefs.getBoolean("excludeWeekend",false)&&(d==DayOfWeek.SATURDAY||d==DayOfWeek.SUNDAY))continue;sum+=pt.value;n++;}
        StringBuilder b=new StringBuilder(date(p.time,"EEE d MMM")+" • "+src+"\nActual "+duration((long)p.value*60000));
        for(String key:new String[]{"recorded","light","deep","rem","awake"}){List<RingProtocol.Point> m=store.list(key,src,p.time,p.time);if(!m.isEmpty())b.append("\n").append(key.substring(0,1).toUpperCase(Locale.UK)).append(key.substring(1)).append("  ").append(duration((long)m.get(0).value*60000));}
        sleepDetail.setText(b.toString());sleepAvg.setText(n==0?"No nights in filtered 30-day range":"30-day average: "+duration((long)(sum/n*60000))+" • "+n+" night records");
    }
    int indexOf(String[] a,String val,int fallback){for(int i=0;i<a.length;i++)if(a[i].equals(val))return i;return fallback;}
    void classes(){
        pageTitle("Classes","Record what you teach, practise or attend.");
        LinearLayout c=card(content);title(c,"Class recorder");label(c,"Class type");classType=spinner(c,CLASS_TYPES,indexOf(CLASS_TYPES,currentClass,0),p->{currentClass=CLASS_TYPES[p];prefs.edit().putString("lastClass",currentClass).apply();});label(c,"Recording mode");classMode=spinner(c,MODES,indexOf(MODES,currentMode,0),p->{currentMode=MODES[p];prefs.edit().putString("lastMode",currentMode).apply();});label(c,"Release / class name");custom=input(c,"e.g. BodyCombat 105",currentDetail);
        gap(c,12);clock=bold("00:00:00",38,accent);clock.setGravity(Gravity.CENTER);c.addView(clock);sessionLabel=text("Choose a class and mode",14,muted);sessionLabel.setGravity(Gravity.CENTER);gap(c,8);c.addView(sessionLabel);
        live=bold("— bpm",24,ink);live.setGravity(Gravity.CENTER);gap(c,10);c.addView(live);classPulseStatus=text("Start a class to collect live heart rate.",13,muted);classPulseStatus.setGravity(Gravity.CENTER);gap(c,6);c.addView(classPulseStatus);
        dual(c,"Start class",()->withRing(s->{if("Off".equals(String.valueOf(classMode.getSelectedItem()))){toast("Choose Teaching, Practice or Participating");return;}if(s.session!=null){toast("A class is already recording");return;}prefs.edit().putString("lastDetail",custom.getText().toString()).apply();s.startClass(String.valueOf(classType.getSelectedItem()),String.valueOf(classMode.getSelectedItem()),custom.getText().toString());refresh(true);}),"Finish & save",()->withRing(s->{if(s.session==null){toast("No class recording to finish");return;}s.finishClass();refresh(true);toast("Class saved. View it in Today or Class history.");}));
        dual(c,"Pause / resume",()->withRing(s->{if(s.session!=null){if(s.session.paused)s.resumeClass();else s.pauseClass();refresh(true);}}),"Add track marker",()->{if(service==null||service.session==null){toast("Start class first");return;}EditText e=new EditText(this);e.setHint("Track name");new AlertDialog.Builder(this).setTitle("Track marker").setView(e).setPositiveButton("Save",(d,w)->service.track(e.getText().toString().trim().isEmpty()?"Track":e.getText().toString().trim())).setNegativeButton("Cancel",null).show();});
        note(c,"Live HR is requested throughout an active class, even with the screen locked or while using your choreography app. If readings stop, the recorder retries. The timer continues through gaps; only valid BPM readings are saved.");button(c,"Understanding class readings",()->showGuide("class"),false);
        LinearLayout hist=card(content);title(hist,"Class history");String[] filters=new String[CLASS_TYPES.length+1];filters[0]="All classes";System.arraycopy(CLASS_TYPES,0,filters,1,CLASS_TYPES.length);spinner(hist,filters,indexOf(filters,historyClass,0),p->{historyClass=filters[p];refreshClassHistory();});sessionHistory=col();hist.addView(sessionHistory);button(hist,"Share class history CSV",this::shareSessions,false);
    }
    void workoutRow(LinearLayout parent,RingStore.Session s,boolean today){
        LinearLayout r=col();r.setPadding(dp(11),dp(10),dp(11),dp(10));r.setBackground(shape(panel2,12));
        r.addView(bold(s.kind+" · "+s.mode,15,ink));
        gap(r,4);r.addView(text(date(s.start,today?"HH:mm":"EEE d MMM HH:mm")+"  •  "+duration(s.activeMs),13,muted));
        RingStore.SessionSummary hr=store.sampleSummary(s.start);
        gap(r,5);
        r.addView(text(hr.count==0?"No live HR recorded":number(hr.average)+" bpm avg • "+hr.peak+" peak • "+hr.count+" samples",13,hr.count==0?muted:accent));
        if(!s.detail.trim().isEmpty()){gap(r,4);r.addView(text(s.detail,12,muted));}
        LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(-1,-2);q.topMargin=dp(7);parent.addView(r,q);
        r.setOnClickListener(v->sessionDialog(s));r.setFocusable(true);
    }
    void refreshTodayWorkouts(){
        if(todayWorkouts==null||todayWorkoutSummary==null)return;
        ZoneId zone=ZoneId.systemDefault();LocalDate day=LocalDate.now();
        List<RingStore.Session> completed=store.completedBetween(day.atStartOfDay(zone).toInstant().toEpochMilli(),day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
        long total=0;for(RingStore.Session s:completed)total+=s.activeMs;
        todayWorkoutSummary.setText(completed.isEmpty()?"No completed workouts today":completed.size()+" completed · "+duration(total));
        todayWorkouts.removeAllViews();
        for(RingStore.Session s:completed)workoutRow(todayWorkouts,s,true);
    }
    void refreshClassHistory(){
        if(sessionHistory==null)return;sessionHistory.removeAllViews();int count=0;
        for(RingStore.Session s:store.sessions()){
            if(s.active||!historyClass.equals("All classes")&&!s.kind.equals(historyClass))continue;
            workoutRow(sessionHistory,s,false);if(++count==100)break;
        }
        if(count==0)note(sessionHistory,"No saved classes in this selection.");
    }
    void sessionDialog(RingStore.Session s){
        LinearLayout body=col();body.setPadding(dp(18),dp(10),dp(18),dp(10));body.addView(text(date(s.start,"EEEE d MMM yyyy HH:mm")+"\n"+s.mode+" • "+duration(s.activeMs)+"\n"+s.detail,14,ink));List<RingProtocol.Point> p=store.samples(s.start);if(!p.isEmpty()){double sum=0,lo=999,hi=0;for(RingProtocol.Point pt:p){sum+=pt.value;lo=Math.min(lo,pt.value);hi=Math.max(hi,pt.value);}gap(body,10);body.addView(bold("Avg "+number(sum/p.size())+" bpm • Max "+number(hi)+" • Min "+number(lo),16,accent));ChartView graph=new ChartView(this,accent,muted,line);body.addView(graph,new LinearLayout.LayoutParams(-1,dp(190)));graph.update(p,s.start,Math.max(s.start+1,s.end),"bpm",15000,false);}else {
            note(body,"No live BPM recorded. The workout duration is saved. Stored ring history may appear after syncing; it is not continuous workout HR.");
            List<RingProtocol.Point> historic=store.list("heart","Ring",s.start,s.end);
            if(!historic.isEmpty()){title(body,"Stored ring readings during class");note(body,historic.size()+" readings from the ring history, not a continuous workout stream.");ChartView fallback=new ChartView(this,accent,muted,line);body.addView(fallback,new LinearLayout.LayoutParams(-1,dp(190)));fallback.update(historic,s.start,Math.max(s.start+1,s.end),"bpm",300000,false);}
        }
        button(body,"What your class readings mean",()->showGuide("class"),false);
        List<String> marks=store.markers(s.start);if(!marks.isEmpty())note(body,"Track markers\n"+String.join("\n",marks));
        ScrollView sv=new ScrollView(this);sv.addView(body);new AlertDialog.Builder(this).setTitle(s.kind).setView(sv).setPositiveButton("Close",null).setNeutralButton("Share",(d,w)->{StringBuilder a=new StringBuilder("timestamp_ms,bpm\n");for(RingProtocol.Point pt:p)a.append(pt.time).append(',').append(pt.value).append('\n');share(a.toString(),"Class readings");}).setNegativeButton("Delete",(d,w)->new AlertDialog.Builder(this).setMessage("Delete this saved class and its live readings?").setPositiveButton("Delete",(x,y)->{store.deleteSession(s.start);refresh(true);}).setNegativeButton("Cancel",null).show()).show();
    }
    void settings(){
        pageTitle("Settings","Device, appearance, backups and updates.");
        LinearLayout dev=card(content);title(dev,"Ring connection");sync=text("Not connected",13,muted);dev.addView(sync);dual(dev,"Reconnect",()->withRing(s->s.reconnect(true)),"Scan for ring",()->withRing(RingService::scan));button(dev,"Connect by Bluetooth address",this::directRingDialog,true);deviceList=col();dev.addView(deviceList);dual(dev,"Scan all devices",()->withRing(RingService::scanAll),"Forget saved ring",()->new AlertDialog.Builder(this).setTitle("Forget saved device?").setMessage("Your readings and class history will be kept. Scan to select the correct ring again.").setPositiveButton("Forget",(d,w)->withRing(RingService::forget)).setNegativeButton("Cancel",null).show());note(dev,"Compatible service advertisements appear first. Match the name and last address digits with QRing. Other devices must pass a protocol check before saving.");dual(dev,"Read battery",()->withRing(RingService::battery),"Disconnect",()->withRing(RingService::disconnect));label(dev,"Automatic sync interval");int[] mins={0,15,30,60,120};int existing=prefs.getInt("syncMinutes",30),idx=2;for(int i=0;i<mins.length;i++)if(mins[i]==existing)idx=i;spinner(dev,new String[]{"Off","15 minutes","30 minutes","1 hour","2 hours"},idx,p->prefs.edit().putInt("syncMinutes",mins[p]).apply());dual(dev,"Read monitoring",()->withRing(RingService::readSettings),"Set heart logging",()->new AlertDialog.Builder(this).setTitle("Ring heart logging interval").setItems(new String[]{"Every 5 min","Every 10 min","Every 15 min","Every 30 min","Every 60 min","Turn off"},(d,w)->withRing(s->s.monitor(new int[]{5,10,15,30,60,0}[w]))).setNegativeButton("Cancel",null).show());note(dev,"Keep QRing force stopped while using this app. A persistent notification keeps the service running. Samsung battery restrictions or a force-stop can still end it.");
        LinearLayout education=card(content);title(education,"Understanding your readings");note(education,"Meanings, typical context, trends, measurement limitations and practical guidance.");button(education,"Open readings guide",this::guideIndex,false);
        LinearLayout app=card(content);title(app,"Appearance");spinner(app,THEME_NAMES,theme,p->{if(p!=theme){theme=p;prefs.edit().putInt("theme",p).apply();colors();setup();}});
        LinearLayout hc=card(content);title(hc,"Health Connect");note(hc,"Optional imports on Android 14+. Imported readings are separate from your direct ring data. No automatic uploads.");button(hc,"Import last 29 days",this::requestHealth,true);button(hc,"Open Health Connect settings",()->{try{startActivity(new Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"));}catch(Exception e){toast("Open Health Connect in Android Settings.");}},false);
        LinearLayout backup=card(content);title(backup,"Backup & restore");note(backup,"Save a private JSON backup to your device or Google Drive using the Android file picker. Restore merges matching records without duplicating them.");dual(backup,"Create backup",()->filePicker(1),"Restore backup",()->filePicker(2));button(backup,"Import V0.9 heart CSV",()->filePicker(3),false);button(backup,"Import V0.9 class CSV",()->filePicker(4),false);
        LinearLayout upd=card(content);title(upd,"App updates");note(upd,"Current version "+BuildConfig.VERSION_NAME+" · build "+BuildConfig.VERSION_CODE+". Requires consistently signed APKs.");button(upd,"Check for updates",()->checkUpdates(true),true);button(upd,"Set GitHub repository",this::repoDialog,false);CheckBox auto=new CheckBox(this);auto.setTextColor(ink);auto.setText("Check for updates when opening");auto.setChecked(prefs.getBoolean("autoUpdate",true));upd.addView(auto);auto.setOnCheckedChangeListener((v,b)->prefs.edit().putBoolean("autoUpdate",b).apply());
        LinearLayout diag=card(content);title(diag,"Compatibility & diagnostics");capList=col();diag.addView(capList);button(diag,"Share Bluetooth diagnostic log",()->withRing(s->share(s.log.toString(),"Ring diagnostics")),false);button(diag,"Choreography connection setup",this::integrationDialog,false);note(diag,"The ring must confirm each sensor. Unsupported replies are not converted into invented readings.");content.addView(text("Smart Ring Studio  •  local-first",12,muted));
    }
    void refresh(boolean forced){
        if(status==null)return;int v=service==null?-1:service.version;boolean changed=forced||v!=lastVersion;lastVersion=v;
        status.setText(service==null?"○ Service not connected":(service.ready?"● ":"○ ")+service.status);status.setTextColor(service!=null&&service.ready?green:muted);battery.setText(service!=null&&service.ready&&service.battery>=0?service.battery+"%":"— %");
        if(sync!=null){String s=service==null?"Awaiting service":service.syncStatus;long ts=prefs.getLong("lastSync",0);sync.setText(s+(ts==0?"":"\nLast replies received "+date(ts,"d MMM HH:mm"))+(tab==4&&service!=null?"\n"+service.monitorStatus:""));}
        if(live!=null){if(service==null)live.setText("Waiting for ring");else if(tab==3){live.setText(service.liveValue>0&&service.liveKind==1?service.liveValue+" bpm":"— bpm");}else live.setText(service.liveStatus);}
        RingStore.Session current=service==null?null:service.session;
        if(clock!=null)clock.setText(current==null?"00:00:00":timer(current.duration()));
        if(sessionLabel!=null){
            String recording=current==null?"No class recording":current.kind+" • "+current.mode+" • "+(current.paused?"Paused":service.ready?"Recording":"Waiting for reconnect")+" • "+current.packets+" live readings";
            if(tab==0&&current!=null)recording+="\n"+timer(current.duration())+"  •  "+(service.liveKind==1&&service.liveValue>0?service.liveValue+" bpm":current.paused?"Paused":"Waiting for valid HR");
            sessionLabel.setText(recording);sessionLabel.setVisibility(tab==0&&current==null?View.GONE:View.VISIBLE);
        }
        if(classPulseStatus!=null){
            if(current==null)classPulseStatus.setText("Start a class to collect live heart rate.");
            else if(current.paused)classPulseStatus.setText("Paused • no new HR samples");
            else if(service.liveKind==1&&service.liveValue>0)classPulseStatus.setText("Live heart rate • "+current.packets+" samples saved • "+Math.max(0,(System.currentTimeMillis()-service.lastLive)/1000)+"s since last reading");
            else classPulseStatus.setText(service.liveStatus+" • "+current.packets+" samples saved");
        }
        if(classType!=null){classType.setEnabled(current==null);classMode.setEnabled(current==null);custom.setEnabled(current==null);}
        // Finished classes change far less often than live pulse notifications.
        int revision=service==null?-1:service.completedRevision;LocalDate todayDate=LocalDate.now();
        if(forced||revision!=lastCompletedRevision||!todayDate.equals(lastWorkoutDate)){
            lastCompletedRevision=revision;lastWorkoutDate=todayDate;
            if(tab==0)refreshTodayWorkouts();if(tab==3)refreshClassHistory();
        }
        if(!changed)return;
        if(tab==0)refreshDashboard();
        if(tab==1){refreshSleep();refreshGraph();}
        if(tab==2)refreshGraph();
        if(deviceList!=null&&service!=null){deviceList.removeAllViews();for(Map.Entry<String,String> e:service.found().entrySet()){String addr=e.getKey();button(deviceList,e.getValue(),()->withRing(s->s.choose(addr)),false);}}
        if(capList!=null&&service!=null){capList.removeAllViews();for(Map.Entry<String,String> e:service.capabilities.entrySet()){LinearLayout r=row();r.setPadding(0,dp(7),0,dp(7));r.addView(bold(e.getKey(),13,ink),new LinearLayout.LayoutParams(0,-2,1));TextView t=text(e.getValue(),12,muted);t.setMaxWidth(dp(180));r.addView(t);capList.addView(r);}}
    }
    void refreshDashboard(){
        for(String key:dashboard.keySet()){TextView value=dashboard.get(key),caption=captions.get(key);if(key.equals("steps")||key.equals("distance")){long start=LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();List<RingProtocol.Point> p=store.list(key,"Ring",start,System.currentTimeMillis());double sum=0;for(RingProtocol.Point x:p)sum+=x.value;value.setText(p.isEmpty()?"—":key.equals("steps")?number(sum):number(sum/1000)+" km");caption.setText("Today • "+p.size()+" activity slots");continue;}
            RingProtocol.Point p=store.latest(key,"Ring");if(p==null){value.setText("—");caption.setText("No stored ring readings");continue;}String unit=key.equals("heart")?" bpm":key.equals("oxygen")?"%":key.equals("temperature")?"°C":"";value.setText(key.equals("sleep")?duration((long)p.value*60000):number(p.value)+unit);caption.setText(date(p.time,"d MMM HH:mm")+" • stored");
        }
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void share(String data,String title){Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,data);startActivity(Intent.createChooser(i,title));}
    void shareMetric(){StringBuilder s=new StringBuilder("timestamp_ms,value,metric,source\n");for(RingProtocol.Point p:selectedPoints())s.append(p.time).append(',').append(p.value).append(',').append(p.metric).append(',').append(p.source).append('\n');share(s.toString(),"Export selected readings");}
    static String csv(String x){return "\""+x.replace("\"","\"\"")+"\"";}
    void shareSessions(){StringBuilder b=new StringBuilder("start_ms,end_ms,mode,readings,class,detail,duration_ms\n");for(RingStore.Session s:store.sessions())if(!s.active)b.append(s.start).append(',').append(s.end).append(',').append(csv(s.mode)).append(',').append(store.samples(s.start).size()).append(',').append(csv(s.kind)).append(',').append(csv(s.detail)).append(',').append(s.activeMs).append('\n');share(b.toString(),"Export classes");}
    void filePicker(int action){
        if(service!=null&&(service.session!=null||service.busy())){toast("Finish recording and sync first");return;}backupAction=action;Intent i=new Intent(action==1?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(action==1?"application/json":"*/*");if(action==1)i.putExtra(Intent.EXTRA_TITLE,"SmartRingStudio-"+date(System.currentTimeMillis(),"yyyy-MM-dd")+".json");startActivityForResult(i,70+action);
    }
    @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r<71||r>74||result!=RESULT_OK||data==null||data.getData()==null)return;backupAction=r-70;Uri u=data.getData();try{if(backupAction==1){try(OutputStream out=getContentResolver().openOutputStream(u,"wt")){if(out==null)throw new IOException("Cannot open destination");out.write(store.backup().toString().getBytes(StandardCharsets.UTF_8));}toast("Backup saved");}else{if(service!=null&&(service.session!=null||service.busy()))throw new IOException("Finish current operation first");String raw=readAll(getContentResolver().openInputStream(u),64*1024*1024);int n=backupAction==2?store.restore(raw):store.importLegacy(raw,backupAction==3);toast("Imported "+n+" records (duplicates merged)");theme=prefs.getInt("theme",0);colors();setup();}}catch(Exception e){toast("Backup / restore failed: "+e.getMessage());}}
    static String readAll(InputStream input,int max)throws IOException{if(input==null)throw new IOException("File not available");try(InputStream in=input;ByteArrayOutputStream b=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(b.size()+n>max)throw new IOException("File too large");b.write(buf,0,n);}return b.toString("UTF-8");}}
    void directRingDialog(){
        EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(18);e.setHint("00:11:22:33:44:55");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(prefs.getString("lastManualAddress",prefs.getString("ring","")));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Connect directly to ring")
            .setMessage("Copy the Bluetooth address from QRing's Me screen. Then force-stop QRing before connecting. No scan is required. Only a verified ring will be saved.")
            .setView(e).setPositiveButton("Connect",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String address=RingDiscovery.normalizeAddress(e.getText().toString());
            if(address==null){e.setError("Enter the 12 hex digits of the Bluetooth address");return;}
            dialog.dismiss();withRing(s->s.connectDirect(address));
        }));
        dialog.show();
    }
    void repoDialog(){EditText e=new EditText(this);e.setSingleLine(true);e.setHint("owner/repository");e.setText(prefs.getString("repo",BuildConfig.UPDATE_REPO));new AlertDialog.Builder(this).setTitle("GitHub repository").setMessage("Enter the owner and repository containing your signed APK Releases. Public releases only.").setView(e).setPositiveButton("Save",(d,w)->{String s=e.getText().toString().trim();if(s.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))prefs.edit().putString("repo",s).apply();else toast("Use owner/repository");}).setNegativeButton("Cancel",null).show();}
    void checkUpdates(boolean manual){String repo=prefs.getString("repo",BuildConfig.UPDATE_REPO);if(!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")){if(manual)repoDialog();return;}new Thread(()->{try{java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL("https://api.github.com/repos/"+repo+"/releases/latest").openConnection();c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","SmartRingStudio");int code=c.getResponseCode();if(code!=200)throw new IOException("No public release ("+code+")");org.json.JSONObject j=new org.json.JSONObject(readAll(c.getInputStream(),1024*1024));c.disconnect();String tag=j.getString("tag_name"),url=j.getString("html_url");String releaseBody=j.optString("body");java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?m)^versionCode:\\s*(\\d+)").matcher(releaseBody);boolean newer=m.find()&&Integer.parseInt(m.group(1))>BuildConfig.VERSION_CODE;if(!newer){if(manual)runOnUiThread(()->toast("Latest release: "+tag+" (no newer build code)"));return;}runOnUiThread(()->{if(isFinishing()||!active)return;new AlertDialog.Builder(this).setTitle("Update available: "+tag).setMessage("Open the signed GitHub release and download its APK. Android checks the signing certificate before installing.").setPositiveButton("Open release",(d,w)->{if(url.startsWith("https://github.com/"))startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}).setNegativeButton("Later",null).show();});}catch(Exception e){if(manual)runOnUiThread(()->toast("Update check: "+e.getMessage()));}}).start();}
    void integrationDialog(){String token=prefs.getString("bridgeToken","");if(token.isEmpty()){token=UUID.randomUUID().toString();prefs.edit().putString("bridgeToken",token).apply();}final String t=token;new AlertDialog.Builder(this).setTitle("Choreography connection").setMessage("Copying this token enables opt-in class events. Regenerate it to disconnect the old pairing. The choreography app needs its corresponding integration update. Keep the token private.\n\n"+t).setPositiveButton("Copy token",(d,w)->{prefs.edit().putBoolean("bridgeEnabled",true).apply();getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Ring pairing token",t));toast("Token copied");}).setNeutralButton("Regenerate",(d,w)->{prefs.edit().remove("bridgeToken").putBoolean("bridgeEnabled",false).apply();integrationDialog();}).setNegativeButton("Close",null).show();}
    void requestHealth(){if(Build.VERSION.SDK_INT<34){toast("Health Connect import needs Android 14 or newer");return;}String[] perms=HealthBridge.permissions();ArrayList<String> missing=new ArrayList<>();for(String p:perms)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),50);else importHealth();}
    void importHealth(){if(Build.VERSION.SDK_INT>=34)HealthBridge.importRecent(this,store,msg->{toast(msg);show(tab);});}
}

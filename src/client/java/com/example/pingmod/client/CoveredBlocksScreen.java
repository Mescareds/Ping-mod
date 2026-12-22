package com.example.pingmod.client;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import com.example.pingmod.client.MemoryConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class CoveredBlocksScreen extends Screen {
 private final Screen parent;
 private int x,y,w,h,row,gap,doneY,contentW,descX,descW;
 private boolean blockOpen,particlesOpen,modsOpen;
 private float blockAnim,particleAnim,modsAnim;
 private int selected,scrollOffset,maxScroll;
 private double scrollRemainder;
 private Button blockButton,particleButton,modsButton,doneButton;
 private final List<Button> controls=new ArrayList<>();
 private final Component[] cachedLabels=new Component[9];
 private final boolean[] cachedLabelStates=new boolean[9];
 // Controls use the screen renderer. Keep button focus, narration and input without drawing a second layer.
 private static final Component DESCRIPTION_LABEL=Component.literal("DESCRIPTION");
 private static final Component RAM_ON=Component.literal("Generate Startup RAM Argument: ON");
 private static final Component RAM_OFF=Component.literal("Generate Startup RAM Argument: OFF");
 private Component ramTargetLabel,heapLabel;
 private int lastTarget=-1,maximumGb;
 private Component lithiumLabel;
 private boolean lithiumLabelState;
 private String cachedDescription;
 private int cachedDescriptionWidth=-1;
 private List<net.minecraft.util.FormattedCharSequence> descriptionLines=List.of();
 private static final Component CAMERA_LABEL=Component.translatable("options.pingmod.camera");
 private static final PingOptions.Toggle[] SETTINGS={
  PingOptions.LEAVES, PingOptions.BLOCKS, PingOptions.BLOCK_ENTITIES, PingOptions.MOBS,
  PingOptions.PARTICLES, PingOptions.LITHIUM, PingOptions.INVENTORY, PingOptions.SECTION, PingOptions.REAR
 };
 private static final Component SCREEN_TITLE=Component.literal("PING MOD SETTINGS");
 private static final Component BLOCK_HEADER=Component.literal("BLOCK");
 private static final Component PARTICLE_HEADER=Component.literal("PARTICLES");
 private static final Component MODS_HEADER=Component.literal("MODS");
 private static final Component DONE_LABEL=Component.translatable("gui.done");
 private static final String[] DESCRIPTIONS={
  "Experimental. Hiding interior leaf faces can change how trees look. Leave off for vanilla leaves.",
  "Checks all six neighboring faces before skipping a block.",
  "Controls whether fully covered block entities are culled.",
  "Controls mob occlusion while keeping mobs visible in spectator mode.",
  "Skips rendering supported distant particles while their simulation continues.",
  "Keeps Lithium’s AI optimizations enabled. The setting is saved to config/lithium.properties; restart Minecraft for the change to take effect.",
  "Caches static inventory-screen layers when enabled. Dynamic item icons, counts, durability, tooltips, and highlights remain live; disabled by default and experimental. The cache implementation is not active yet.",
  "Choose a startup heap target. Ping Mod writes an -Xmx argument to config/pingmod-memory-arguments.txt; add it to your launcher and restart Minecraft. This cannot resize the running Java heap.",
  "Enable Smooth Camera and set strength above 0% to soften mouse turns. Motion blur is still in development.",
  "Reuse block states during one section build. Block changes are picked up when the section rebuilds. Independent of six-face culling.",
  "Skip bounds entirely within 50 degrees of the direction directly behind the camera. Simulation continues."
 };
 public CoveredBlocksScreen(Screen parent){super(Component.translatable("options.pingmod.menuTitle"));this.parent=parent;}
 private void layout(){
  int m=Math.max(8,Math.min(22,width/32)); w=Math.min(900,width-m*2); h=Math.min(550,height-m*2);
  x=(width-w)/2; y=(height-h)/2; row=Math.max(20,Math.min(28,h/17)); gap=5;
  contentW=Math.max(1,w*58/100-36); descX=x+w*62/100; descW=Math.max(1,x+w-descX-18); doneY=y+h-row-14;
 }
 @Override protected void init(){
  layout();
  maximumGb=0;
  heapLabel=null;
  cachedDescription=null;
  blockButton=header(b->blockOpen=!blockOpen); particleButton=header(b->particlesOpen=!particlesOpen); modsButton=header(b->modsOpen=!modsOpen);
  addWidget(blockButton);addWidget(particleButton);addWidget(modsButton);
  controls.clear();
  for(int i=0;i<SETTINGS.length;i++){final int n=i;Button b=Button.builder(Component.empty(),v->{selected=n>=7?n+2:n;if(n!=5){setValue(n,!getValue(n));v.setMessage(label(n));}else if(n==5){LithiumToggle.toggle();v.setMessage(Component.literal("Entity Optimizations: "+(LithiumToggle.isEnabled()?"ON":"OFF")));}}).bounds(x+18,y+90,contentW,row).build();b.setAlpha(0);b.active=false;controls.add(b);addWidget(b);}
  doneButton=Button.builder(Component.translatable("gui.done"),b->Minecraft.getInstance().gui.setScreen(parent)).bounds(x+18,doneY,contentW,row).build();doneButton.setAlpha(0);addWidget(doneButton);
 }
 private Button header(Button.OnPress action){Button b=Button.builder(Component.empty(),action).bounds(x+18,y+45,contentW,row+7).build();b.setAlpha(0);return b;}
 @Override public void tick(){super.tick();if(modsAnim>.01f)heapLabel=null;blockAnim=step(blockAnim,blockOpen);particleAnim=step(particleAnim,particlesOpen);modsAnim=step(modsAnim,modsOpen);}
 private static float step(float v,boolean open){float d=(open?1:0)-v;return Math.abs(d)<.018f?(open?1:0):v+d*.30f;}
 private boolean getValue(int i){return SETTINGS[i].getter().get();}
 private void setValue(int i,boolean v){SETTINGS[i].setter().accept(v);}
 private Component label(int i){
  boolean value=getValue(i);
  if(cachedLabels[i]==null||cachedLabelStates[i]!=value){
   String k=SETTINGS[i].key();
   cachedLabels[i]=Component.translatable(k+(value?".on":".off"));
   cachedLabelStates[i]=value;
  }
  return cachedLabels[i];
 }
 @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float pt){
  int bx=x+18, bw=contentW, headH=row+7;
  int by=y+42, py=by+headH+gap+(int)(6*(row+gap)*blockAnim), myy=py+headH+gap+(int)((row+gap)*particleAnim);
  int contentBottom=myy+headH+gap+(int)(6*(row+gap)*modsAnim), maxViewportBottom=doneY-12;
  maxScroll=Math.max(0,contentBottom-maxViewportBottom); scrollOffset=Math.max(0,Math.min(scrollOffset,maxScroll)); int sy=scrollOffset;
  int viewportTop=y+38, viewportBottom=doneY-8;
  position(blockButton,bx,by-sy,bw,headH);blockButton.active=fullyVisible(by-sy,headH,viewportTop,viewportBottom);
  position(particleButton,bx,py-sy,bw,headH);particleButton.active=fullyVisible(py-sy,headH,viewportTop,viewportBottom);
  position(modsButton,bx,myy-sy,bw,headH);modsButton.active=fullyVisible(myy-sy,headH,viewportTop,viewportBottom);
  int firstRow=by+headH+gap-sy,particleRow=py+headH+gap-sy;
  for(int i=0;i<5;i++){Button b=controls.get(i);int itemY=i<4?firstRow+i*(row+gap):particleRow;position(b,bx,itemY,bw,row);Component text=label(i);if(b.getMessage()!=text)b.setMessage(text);b.active=(i<4?blockAnim>.97f:particleAnim>.97f)&&fullyVisible(itemY,row,viewportTop,viewportBottom);}
  Button sectionControl=controls.get(7);
  int sectionY=firstRow+4*(row+gap);
  position(sectionControl,bx,sectionY,bw,row);
  sectionControl.setMessage(label(7));
  sectionControl.active=blockAnim>.97f&&fullyVisible(sectionY,row,viewportTop,viewportBottom);
  Button rearControl=controls.get(8);
  int rearY=sectionY+row+gap;
  position(rearControl,bx,rearY,bw,row);
  rearControl.setMessage(label(8));
  rearControl.active=blockAnim>.97f&&fullyVisible(rearY,row,viewportTop,viewportBottom);
  Button lithiumControl=controls.get(5);int lithiumY=myy-sy+headH+gap;position(lithiumControl,bx,lithiumY,bw,row);lithiumControl.active=modsAnim>.97f&&fullyVisible(lithiumY,row,viewportTop,viewportBottom);
  Button inventoryCacheControl=controls.get(6);int inventoryY=myy-sy+headH+gap+row+gap;position(inventoryCacheControl,bx,inventoryY,bw,row);inventoryCacheControl.setMessage(label(6));inventoryCacheControl.active=modsAnim>.97f&&fullyVisible(inventoryY,row,viewportTop,viewportBottom);
  position(doneButton,bx,doneY,bw,row);doneButton.active=true;
  rounded(g,x,y,w,h,0xD0181818);rounded(g,descX,y+12,descW,h-24,0xE0101010);
  super.extractRenderState(g,mx,my,pt);
  g.centeredText(font,SCREEN_TITLE,x+w/2,y+16,0xFFFF5555);
  g.enableScissor(x+10,y+38,descX-8,doneY-8);
  drawHeader(g,"BLOCK",bx,by-sy,bw,headH,blockAnim,mx,my);
  drawHeader(g,"PARTICLES",bx,py-sy,bw,headH,particleAnim,mx,my);
  drawHeader(g,"MODS",bx,myy-sy,bw,headH,modsAnim,mx,my);
  for(int i=0;i<4;i++)drawSetting(g,bx,firstRow+i*(row+gap),bw,row,i,blockAnim,mx,my);
  drawSetting(g,bx,sectionY,bw,row,7,blockAnim,mx,my);
  drawSetting(g,bx,rearY,bw,row,8,blockAnim,mx,my);
  drawSetting(g,bx,particleRow,bw,row,4,particleAnim,mx,my);
  if(modsAnim>.01f){
  int lithiumDrawY=myy-sy+headH+gap;boolean lithiumEnabled=LithiumToggle.isEnabled();if(lithiumLabel==null||lithiumLabelState!=lithiumEnabled){lithiumLabel=Component.literal("Entity Optimizations: "+(lithiumEnabled?"ON":"OFF"));lithiumLabelState=lithiumEnabled;}rounded(g,bx,lithiumDrawY,bw,row,alpha(0xFF303030,modsAnim));g.centeredText(font,lithiumLabel,bx+bw/2,lithiumDrawY+(row-8)/2,alpha(0xFFFFFFFF,modsAnim));
  drawSetting(g,bx,myy-sy+headH+gap+row+gap,bw,row,6,modsAnim,mx,my);
   int memoryY=myy-sy+headH+gap+2*(row+gap);
   rounded(g,bx,memoryY,bw,row,alpha(0xFF303030,modsAnim));
   g.centeredText(font,MemoryConfig.isEnabled()?RAM_ON:RAM_OFF,bx+bw/2,memoryY+(row-8)/2,alpha(0xFFFFFFFF,modsAnim));
   int sliderY=myy-sy+headH+gap+3*(row+gap);
   rounded(g,bx,sliderY,bw,row,alpha(0xFF303030,modsAnim));
   int target=MemoryConfig.getTargetGb();
   if(target!=lastTarget){
    lastTarget=target;
    ramTargetLabel=Component.literal("Startup RAM Target: "+target+" GB");
   }
   g.centeredText(font,ramTargetLabel,bx+bw/2,sliderY+2,alpha(0xFFFFFFFF,modsAnim));
   int trackLeft=bx+22,trackRight=bx+bw-22,trackY=sliderY+row-6;
   g.fill(trackLeft,trackY-1,trackRight,trackY+1,alpha(0xFF777777,modsAnim));
   int maxGb=maximumGb();
   int knobX=trackLeft+(trackRight-trackLeft)*(target-2)/Math.max(1,maxGb-2);
   rounded(g,knobX-4,trackY-4,8,8,alpha(0xFFFF5555,modsAnim));
   int cameraY=myy-sy+headH+gap+4*(row+gap);
   rounded(g,bx,cameraY,bw,row,alpha(0xFF303030,modsAnim));
   g.centeredText(font,CAMERA_LABEL,bx+bw/2,cameraY+(row-8)/2,alpha(0xFFFFFFFF,modsAnim));
   int heapY=myy-sy+headH+gap+5*(row+gap);
   rounded(g,bx,heapY,bw,row,alpha(0xFF303030,modsAnim));
   if(heapLabel==null){
    long used=MemoryConfig.getUsedHeapMb(), max=MemoryConfig.getMaxHeapMb();
    String heapText="Heap: "+(used/1024)+"."+(used%1024*10/1024)+" / "+(max/1024)+" GB ("+Math.min(100L,used*100L/max)+"%)";
    heapLabel=Component.literal(heapText);
   }
   g.centeredText(font,heapLabel,bx+bw/2,heapY+(row-8)/2,alpha(0xFFFFFFFF,modsAnim));
  }
  g.disableScissor(); drawScrollbar(g,sy);
  rounded(g,bx,doneY,bw,row,0xFF303030);g.centeredText(font,DONE_LABEL,bx+bw/2,doneY+(row-8)/2,0xFFFFFFFF);
  g.centeredText(font,DESCRIPTION_LABEL,descX+descW/2,y+34,0xFFFF6666);
  String d=selected<DESCRIPTIONS.length?DESCRIPTIONS[selected]:"Choose a setting to see its description.";int descriptionWidth=Math.max(1,descW-24);
  if(!d.equals(cachedDescription)||descriptionWidth!=cachedDescriptionWidth){cachedDescription=d;cachedDescriptionWidth=descriptionWidth;descriptionLines=font.split(Component.literal(d),descriptionWidth);}
  int ty=y+66;
  for(net.minecraft.util.FormattedCharSequence line:descriptionLines){g.centeredText(font,line,descX+descW/2,ty,0xFFEAEAEA);ty+=font.lineHeight+4;}
 }
 @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick){
  double mx=event.x(), my=event.y();
  if(event.button()!=InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event,doubleClick);

  int bx=x+18,bw=contentW,headH=row+7;
  int by=y+42;
  int py=by+headH+gap+(int)(6*(row+gap)*blockAnim);
  int myy=py+headH+gap+(int)((row+gap)*particleAnim);
  int viewportTop=y+38, viewportBottom=doneY-8;
  int sy=scrollOffset;

  // Handle the custom-drawn controls directly. Their visual buttons are
  // intentionally transparent, so relying on widget hit-testing is fragile.
  if(fullyVisible(doneY,row,y,height) && inside(mx,my,bx,doneY,bw,row)){
   Minecraft.getInstance().gui.setScreen(parent);
   return true;
  }
  int blockY=by-sy, particleY=py-sy, modsY=myy-sy;
  if(fullyVisible(blockY,headH,viewportTop,viewportBottom)&&inside(mx,my,bx,blockY,bw,headH)){
   blockOpen=!blockOpen; return true;
  }
  if(fullyVisible(particleY,headH,viewportTop,viewportBottom)&&inside(mx,my,bx,particleY,bw,headH)){
   particlesOpen=!particlesOpen; return true;
  }
  if(fullyVisible(modsY,headH,viewportTop,viewportBottom)&&inside(mx,my,bx,modsY,bw,headH)){
   modsOpen=!modsOpen; return true;
  }

  for(int i=0;i<6;i++){
   int itemY=by+headH+gap+i*(row+gap)-sy;
   if(blockAnim>.97f&&fullyVisible(itemY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,itemY,bw,row)){
    int setting=i>=4?i+3:i;
    selected=i>=4?i+5:i;
    setValue(setting,!getValue(setting));
    return true;
   }
  }
  int particleRow=py+headH+gap-sy;
  if(particleAnim>.97f&&fullyVisible(particleRow,row,viewportTop,viewportBottom)&&inside(mx,my,bx,particleRow,bw,row)){
   selected=4;setValue(4,!getValue(4));return true;
  }

  if(modsAnim>.97f){
   int lithiumY=myy-sy+headH+gap;
   if(fullyVisible(lithiumY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,lithiumY,bw,row)){
    selected=5;LithiumToggle.toggle();return true;
   }
   int inventoryY=lithiumY+row+gap;
   if(fullyVisible(inventoryY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,inventoryY,bw,row)){
    selected=6;setValue(6,!getValue(6));return true;
   }
   int memoryY=lithiumY+2*(row+gap);
   if(fullyVisible(memoryY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,memoryY,bw,row)){
    MemoryConfig.setEnabled(!MemoryConfig.isEnabled());selected=7;return true;
   }
   int sliderY=lithiumY+3*(row+gap);
   if(fullyVisible(sliderY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,sliderY,bw,row)){
    int left=bx+22,right=bx+bw-22;
    double ratio=Math.max(0.0,Math.min(1.0,(mx-left)/(double)Math.max(1,right-left)));
    int maxGb=maximumGb();
    MemoryConfig.setTargetGb(2+(int)Math.round(ratio*(maxGb-2)));
    selected=7;return true;
   }
   int cameraY=lithiumY+4*(row+gap);
   if(fullyVisible(cameraY,row,viewportTop,viewportBottom)&&inside(mx,my,bx,cameraY,bw,row)){
    selected=8;
    Minecraft.getInstance().gui.setScreen(new CameraSettingsScreen(this));
    return true;
   }
  }
  return super.mouseClicked(event,doubleClick);
 }
 @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical){
  if(mx>=x&&mx<descX-8&&my>=y+38&&my<doneY-8&&maxScroll>0){
   // Keep fractional wheel/trackpad movement instead of truncating every event.
   // Small trackpad deltas otherwise become zero and make the menu feel stuck.
   double movement=-vertical*row*2.0+scrollRemainder;
   int wholeMovement=(int)movement;
   scrollRemainder=movement-wholeMovement;
   int nextOffset=Math.max(0,Math.min(maxScroll,scrollOffset+wholeMovement));
   if(nextOffset==0||nextOffset==maxScroll)scrollRemainder=0.0;
   scrollOffset=nextOffset;
   return true;
  }
  return super.mouseScrolled(mx,my,horizontal,vertical);
 }
 private void drawScrollbar(GuiGraphicsExtractor g,int offset){
  int trackX=x+w-18,top=y+42,bottom=doneY-12,trackH=Math.max(1,bottom-top);
  rounded(g,trackX,top,6,trackH,0xFF050505);
  int contentH=trackH+maxScroll,thumbH=Math.max(18,(int)((float)trackH*trackH/contentH));
  int thumbY=top+(maxScroll==0?0:(trackH-thumbH)*offset/maxScroll);
  rounded(g,trackX,thumbY,6,thumbH,0xFF555555);
 }
 private int maximumGb(){
  if(maximumGb==0)maximumGb=MemoryConfig.getRecommendedMaximumGb();
  return maximumGb;
 }
 private void position(Button b,int px,int py,int pw,int ph){
  if(b.getX()!=px)b.setX(px);
  if(b.getY()!=py)b.setY(py);
  if(b.getWidth()!=pw)b.setWidth(pw);
  if(b.getHeight()!=ph)b.setHeight(ph);
 }
 private void drawHeader(GuiGraphicsExtractor g,String name,int px,int py,int pw,int ph,float a,int mx,int my){rounded(g,px,py,pw,ph,inside(mx,my,px,py,pw,ph)?0xFFFF5555:0xFFDA2929);Component heading=switch(name){case "BLOCK"->BLOCK_HEADER;case "PARTICLES"->PARTICLE_HEADER;default->MODS_HEADER;};g.centeredText(font,heading,px+pw/2,py+(ph-8)/2,0xFFFFFFFF);arrow(g,px+pw-20,py+ph/2,a);}
 private void drawSetting(GuiGraphicsExtractor g,int px,int py,int pw,int ph,int i,float a,int mx,int my){if(a<=.01f)return;rounded(g,px,py,pw,ph,alpha(inside(mx,my,px,py,pw,ph)?0xFF494949:0xFF303030,a));g.centeredText(font,label(i),px+pw/2,py+(ph-8)/2,alpha(0xFFFFFFFF,a));}
 private static int alpha(int c,float a){return (Math.max(0,Math.min(255,(int)(a*255)))<<24)|(c&0xffffff);}
 private static void arrow(GuiGraphicsExtractor g,int cx,int cy,float a){int s=5;if(a<.5f){g.fill(cx-2,cy-s,cx,cy+s+1,0xffffffff);g.fill(cx,cy-s+2,cx+3,cy+s-1,0xffffffff);g.fill(cx+3,cy-s+4,cx+5,cy+s-3,0xffffffff);}else{g.fill(cx-s,cy-2,cx+s+1,cy,0xffffffff);g.fill(cx-s+2,cy,cx+s-1,cy+3,0xffffffff);g.fill(cx-s+4,cy+3,cx+s-3,cy+5,0xffffffff);}}
 private static boolean fullyVisible(int itemY,int itemHeight,int viewportTop,int viewportBottom){return itemY>=viewportTop&&itemY+itemHeight<=viewportBottom;}
 private static boolean inside(double mx,double my,int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}

 // Merge neighboring scanlines of equal width. Preserve both overlapping fills
 // on translucent panels, where changing the overlap would change opacity.
 private static final int[][] INSETS=cornerInsets();
 private static int[][] cornerInsets(){
  int[][] result=new int[10][];
  for(int r=0;r<=9;r++){
   result[r]=new int[r];
   for(int q=0;q<r;q++){
    double dy=r-q-.5;
    result[r][q]=(int)Math.ceil(r-Math.sqrt(r*r-dy*dy));
   }
  }
  return result;
 }
 private static void rounded(GuiGraphicsExtractor g,int x,int y,int w,int h,int c){
  if(w<=0||h<=0||(c>>>24)==0)return;
  int r=Math.min(9,Math.min(w/2,h/2));
  if((c>>>24)!=255)g.fill(x+r,y,x+w-r,y+h,c);
  if(h>2*r)g.fill(x,y+r,x+w,y+h-r,c);
  int[] insets=INSETS[r];
  for(int q=0;q<r;){
   int inset=insets[q],end=q+1;
   while(end<r&&insets[end]==inset)end++;
   g.fill(x+inset,y+q,x+w-inset,y+end,c);
   g.fill(x+inset,y+h-end,x+w-inset,y+h-q,c);
   q=end;
  }
 }
}

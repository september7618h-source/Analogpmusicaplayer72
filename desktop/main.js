const {app,BrowserWindow,dialog,ipcMain,net,protocol,screen,shell}=require('electron');
const {autoUpdater,CancellationToken}=require('electron-updater');
const path=require('path');
const fs=require('fs');
const data=require('./data');
const {pathToFileURL}=require('url');

const WWW=path.join(__dirname,'www');
protocol.registerSchemesAsPrivileged([{scheme:'app',privileges:{standard:true,secure:true,supportFetchAPI:true,stream:true}}]);

let win,updWin,version=null;
function createWindow(){
  // Интерфейс рассчитан на телефон, поэтому сначала окно узкое
  win=new BrowserWindow({width:430,height:860,minWidth:360,minHeight:600,fullscreenable:true,
    title:'Аналог',backgroundColor:'#000208',autoHideMenuBar:true,icon:path.join(WWW,'icon.png'),
    webPreferences:{preload:path.join(__dirname,'preload.js')}});
  win.removeMenu();
  applySize(savedSize());
  win.webContents.on('did-finish-load',()=>win.webContents.insertCSS('::-webkit-scrollbar{display:none}'));
  win.webContents.setWindowOpenHandler(({url})=>{if(url.startsWith('https:'))shell.openExternal(url);return{action:'deny'}});
  // Вместо белого экрана показываем причину; F12 открывает консоль
  const report=text=>dialog.showErrorBox('Аналог '+app.getVersion(),text);
  win.webContents.on('did-fail-load',(e,code,desc,url,main)=>{if(main&&code!==-3)report('Не загрузилась страница: '+code+' '+desc)});
  win.webContents.on('render-process-gone',(e,d)=>report('Окно остановилось: '+d.reason));
  // F11: на весь экран и обратно
  win.webContents.on('before-input-event',(e,k)=>{
    if(k.type!=='keyDown'||k.isAutoRepeat)return;
    if(k.key==='F12')win.webContents.toggleDevTools();
    else if(k.key==='F11'||k.code==='F11'){e.preventDefault();win.setFullScreen(!win.isFullScreen())}
    else if(k.key==='Escape'&&win.isFullScreen())win.setFullScreen(false);
  });
  win.loadURL('app://analog/index.html').catch(x=>console.error(x));
}

function updates(){
  if(!app.isPackaged)return;
  autoUpdater.autoDownload=false;
  autoUpdater.autoInstallOnAppQuit=false;
  autoUpdater.on('error',e=>console.error(e));
  autoUpdater.on('update-available',info=>{version=info.version;win.webContents.send('update',version)});
  autoUpdater.on('download-progress',p=>{const n=Math.round(p.percent);run(`show('Скачиваю: ${n}%',${n})`)});
  autoUpdater.on('update-downloaded',()=>{
    if(!updWin)return;
    run("show('Устанавливаю, плеер сейчас перезапустится',100)");
    // Тихая установка (без окна Windows) и запуск новой версии
    setTimeout(()=>autoUpdater.quitAndInstall(true,true),1200);
  });
  autoUpdater.checkForUpdates().catch(e=>console.error(e));
}
const run=code=>updWin?.webContents.executeJavaScript(code).catch(()=>{});

ipcMain.handle('pending',()=>version);
ipcMain.on('install',async(e,theme)=>{
  if(updWin)return updWin.focus();
  const token=new CancellationToken();
  updWin=new BrowserWindow({parent:win,width:380,height:210,frame:false,resizable:false,maximizable:false,
    fullscreenable:false,show:false,backgroundColor:'#000208'});
  updWin.on('closed',()=>{updWin=null;token.cancel()});
  try{
    await updWin.loadFile(path.join(__dirname,'update.html'),{query:theme});
    updWin.show();
    await autoUpdater.downloadUpdate(token);
  }catch(x){console.error(x);run(`show(${JSON.stringify('Не удалось обновить: '+(x?.message||x))})`)}
});

// Размер окна
const SIZES=['430x860','1280x720','1366x768','1600x900','1920x1080','2560x1440'];
let BASE,moveError;
const savedSize=()=>{try{return JSON.parse(fs.readFileSync(path.join(BASE,'window.json'),'utf8')).mode}catch{return'max'}};
const fits=m=>{const [w,h]=m.split('x').map(Number),a=screen.getDisplayMatching(win.getBounds()).workAreaSize;return w<=a.width&&h<=a.height};
function applySize(mode){
  if(mode==='full')return win.setFullScreen(true);
  win.setFullScreen(false);
  if(!SIZES.includes(mode)||!fits(mode))return win.maximize();
  win.unmaximize();
  win.setSize(...mode.split('x').map(Number));
  win.center();
}
ipcMain.handle('size:get',()=>({mode:savedSize(),list:SIZES.filter(fits)}));
ipcMain.handle('size:set',(e,mode)=>{
  if(mode!=='max'&&mode!=='full'&&!SIZES.includes(mode))return;
  applySize(mode);
  fs.writeFileSync(path.join(BASE,'window.json'),JSON.stringify({mode}));
});
// Где лежат файлы и их перенос
ipcMain.handle('files:get',()=>({data:app.getPath('userData'),program:path.dirname(app.getPath('exe'))}));
ipcMain.handle('files:open',(e,which)=>shell.openPath(which==='program'?path.dirname(app.getPath('exe')):app.getPath('userData')));
ipcMain.handle('files:move',async()=>{
  const pick=await dialog.showOpenDialog(win,{title:'Куда перенести данные',properties:['openDirectory','createDirectory']});
  if(pick.canceled)return;
  const answer=await dialog.showMessageBox(win,{type:'question',buttons:['Перенести','Отмена'],defaultId:1,cancelId:1,
    message:'Перенести данные и перезапустить плеер?',detail:'Новое место: '+path.join(pick.filePaths[0],'Analog-data')});
  if(answer.response!==0)return;
  try{data.plan(BASE,app.getPath('userData'),pick.filePaths[0])}catch(x){return x.message}
  app.relaunch(process.env.APPIMAGE?{execPath:process.env.APPIMAGE}:{});app.quit();
});

// Блокировка берётся до смены папки, чтобы она была общей для всех запусков
BASE=app.getPath('userData');
let ready=app.requestSingleInstanceLock();
if(ready)try{const r=data.resolve(BASE);moveError=r.error;app.setPath('userData',r.dir)}
catch(x){ready=false;dialog.showErrorBox('Аналог',x.message)}
if(!ready)app.quit();
else{
  app.on('second-instance',()=>{if(win){if(win.isMinimized())win.restore();win.focus()}});
  app.whenReady().then(()=>{
    protocol.handle('app',r=>{
      const file=path.join(WWW,decodeURIComponent(new URL(r.url).pathname));
      return file.startsWith(WWW+path.sep)?net.fetch(pathToFileURL(file).toString()):new Response(null,{status:404});
    });
    createWindow();
    if(moveError)dialog.showErrorBox('Аналог',moveError);
    win.webContents.once('did-finish-load',updates);
  });
  app.on('window-all-closed',()=>app.quit());
}

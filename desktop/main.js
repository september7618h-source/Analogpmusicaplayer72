const {app,BrowserWindow,dialog,ipcMain,net,protocol,shell}=require('electron');
const {autoUpdater}=require('electron-updater');
const {CancellationToken}=require('builder-util-runtime');
const path=require('path');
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

if(!app.requestSingleInstanceLock())app.quit();
else{
  app.on('second-instance',()=>{if(win){if(win.isMinimized())win.restore();win.focus()}});
  app.whenReady().then(()=>{
    protocol.handle('app',r=>{
      const file=path.join(WWW,decodeURIComponent(new URL(r.url).pathname));
      return file.startsWith(WWW+path.sep)?net.fetch(pathToFileURL(file).toString()):new Response(null,{status:404});
    });
    createWindow();
    win.webContents.once('did-finish-load',updates);
  });
  app.on('window-all-closed',()=>app.quit());
}

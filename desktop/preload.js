const {contextBridge,ipcRenderer}=require('electron');
contextBridge.exposeInMainWorld('desktop',{
  onUpdate(cb){ipcRenderer.on('update',(e,v)=>cb(v));ipcRenderer.invoke('pending').then(v=>v&&cb(v))},
  install:theme=>ipcRenderer.send('install',theme)
});

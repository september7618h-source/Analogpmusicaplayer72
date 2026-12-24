const {contextBridge,ipcRenderer}=require('electron');
contextBridge.exposeInMainWorld('desktop',{
  onUpdate(cb){ipcRenderer.on('update',(e,v)=>cb(v));ipcRenderer.invoke('pending').then(v=>v&&cb(v))},
  install:theme=>ipcRenderer.send('install',theme),
  getSize:()=>ipcRenderer.invoke('size:get'),
  setSize:mode=>ipcRenderer.invoke('size:set',mode),
  getFiles:()=>ipcRenderer.invoke('files:get'),
  openFolder:which=>ipcRenderer.invoke('files:open',which),
  moveData:()=>ipcRenderer.invoke('files:move')
});

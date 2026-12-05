const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('hotel', {
  run: (command, fields = []) => ipcRenderer.invoke('hotel:run', command, fields),
});

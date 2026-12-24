// Папка с данными плеера (музыка, статистика, настройки) и её перенос
const fs=require('fs'),path=require('path');
const POINTER='location.json';
// Служебные файлы, которые остаются в стандартной папке
const KEEP=new Set([POINTER,'window.json','lockfile','SingletonLock','SingletonCookie','SingletonSocket']);

const read=base=>{
  try{return JSON.parse(fs.readFileSync(path.join(base,POINTER),'utf8'))}
  catch(e){if(e.code==='ENOENT')return{};throw e}
};
const write=(base,data)=>{
  const file=path.join(base,POINTER);
  fs.mkdirSync(base,{recursive:true});
  fs.writeFileSync(file+'.tmp',JSON.stringify(data));
  fs.renameSync(file+'.tmp',file);
};
const inside=(a,b)=>{const r=path.relative(a,b);return !r||(!r.startsWith('..')&&!path.isAbsolute(r))};

function copy(from,to){
  fs.mkdirSync(to,{recursive:true});
  for(const e of fs.readdirSync(from,{withFileTypes:true})){
    if(KEEP.has(e.name))continue;
    const a=path.join(from,e.name),b=path.join(to,e.name);
    if(e.isDirectory())copy(a,b);
    else if(e.isFile())fs.copyFileSync(a,b);
  }
}

// Запоминает перенос; само копирование идёт при следующем запуске, пока файлы не заняты
function plan(base,current,parent){
  const to=path.join(parent,'Analog-data');
  if(inside(current,to)||inside(to,current)||inside(base,to))throw new Error('Выберите папку вне текущей папки с данными');
  if(fs.existsSync(to)&&fs.readdirSync(to).length)throw new Error('В выбранном месте уже есть непустая папка Analog-data');
  fs.accessSync(parent,fs.constants.W_OK);
  write(base,{...read(base),move:to});
  return to;
}

// Возвращает папку с данными; если запланирован перенос, выполняет его
function resolve(base){
  const info=read(base),current=info.dir||base;
  if(!fs.existsSync(current)&&current!==base)throw new Error('Не найдена папка с данными:\n'+current+'\nПодключите диск и запустите плеер снова.');
  if(!info.move)return{dir:current};
  const to=info.move,fresh=!fs.existsSync(to)||!fs.readdirSync(to).length;
  try{
    if(!fresh)throw new Error('Папка назначения уже не пустая');
    copy(current,to);
    write(base,{dir:to});
  }catch(e){
    // Копия неполная: убираем её и работаем со старой папкой
    if(fresh)fs.rmSync(to,{recursive:true,force:true});
    write(base,info.dir?{dir:info.dir}:{});
    return{dir:current,error:'Не удалось перенести данные: '+e.message+'\nОни остались на прежнем месте.'};
  }
  // Старые файлы удаляются только после успешного копирования
  try{
    for(const name of fs.readdirSync(current))if(!KEEP.has(name))fs.rmSync(path.join(current,name),{recursive:true,force:true});
    if(current!==base)fs.rmdirSync(current);
  }catch(e){console.error(e)}
  return{dir:to};
}
module.exports={plan,resolve};

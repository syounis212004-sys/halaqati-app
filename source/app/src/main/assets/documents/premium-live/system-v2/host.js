(async()=>{'use strict';const root=document.getElementById('preview');try{
 const request=window.HALAQATI_LIVE_REQUEST;delete window.HALAQATI_LIVE_REQUEST;
 if(!request)throw Error('NO_REQUEST');
 const style=HalaqatiStyleConfig.validate({...HalaqatiStyleConfig.defaults(),...request.style});style.density=request.compact?'compact':'comfortable';
 style.economic=request.economic===true;style.pattern=style.pattern&&!style.economic;
 style.orientation=request.landscape===true?'landscape':'portrait';
 if(request.model.emeraldLayout==='family-v43'){await HalaqatiEmeraldFamilyPages.render(root,request.model,style,request);root.dataset.state='ready';return;}
 const doc=HalaqatiLiveDocumentAdapter.render(request.model,{diagnosticOnly:true,style});
 if(request.paged===true)await HalaqatiLivePages.render(root,doc,request.model,style);
 else{root.replaceChildren(doc);root.dataset.mode='continuous'}
 root.dataset.state='ready';
}catch(e){root.replaceChildren(document.createTextNode('تعذر تجهيز معاينة السجلات الجديدة أو تقسيم الصفحات.'));root.dataset.state='failed';}})();

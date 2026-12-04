package ir.arnika.fintoagent
const val FINTO="ir.finto.attendance"
/** Test double for durable receipt API. Does not test Android SharedPreferences. */
class CorrectionStore {
    val states=mutableMapOf<String,String>();var message="";var saveOK=true
    fun isPending(k:String)=states[k]=="DRAFT"
    fun markAttempted(k:String):Boolean {if(!saveOK||!isPending(k))return false;states[k]="REVIEW";return true}
    fun acknowledge(k:String):Boolean {if(!saveOK||states[k]!="REVIEW")return false;states[k]="UI_ACK";return true}
    fun setBatchMessage(s:String){message=s}
}

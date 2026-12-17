package com.mohammedsamir.halaqati.domain.report.v2

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Collections

/** Single-statement visible evidence. Never a fresh snapshot or permission receipt. */
internal object AtomicSessionSourceV2 {
    data class Request(val circle: String,val from: String,val to: String,
        val track: String,val kind: String,val student: String?,val family:String="session")
    data class Session(val id: String,val date: String,val kind: String,val closed: Boolean)
    data class Attendance(val id:String,val session:Session,val student:String,val name:String,val status:String)
    data class Recitation(val id:String,val session:Session,val student:String,val name:String,val activity:String,
        val fields:Map<String,String?>,val evaluation:String?=null,val scoringVersion:String?=null)
    data class Evidence(val attendance:List<Attendance>,val recitations:List<Recitation>,
        val sessions:List<Session>,val fingerprint:String,val behavior:List<Behavior> = emptyList())
    data class Behavior(val id:String,val session:Session,val student:String,val name:String,val behavior:String?,val score:String?)
    private val uuid=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val number=Regex("-?[0-9]{1,30}(\\.[0-9]{1,20})?")
    private val kinds=setOf("tasmee","sard","review","test","tajweed","tilawah","lesson","other")
    private val numericFields=listOf("startSurah","startAyah","endSurah","endAyah","startPage","endPage","pages","mistakes","prompts","quality","points","programScore")
    private fun obj(v:Any?)=v as? Map<*,*> ?: error("ATOMIC_OBJECT_REQUIRED")
    private fun exact(m:Map<*,*>,keys:Set<String>)=check(m.keys==keys){"ATOMIC_FIELD_MISMATCH"}
    private fun text(m:Map<*,*>,key:String,max:Int=160)=(m[key] as? String)?.takeIf{
        it.isNotBlank()&&it.length<=max&&it.none(Char::isISOControl)
    }?:error("ATOMIC_INVALID_TEXT")
    private fun id(m:Map<*,*>,key:String)=text(m,key).also{check(uuid.matches(it))}
    private fun date(s:String)=LocalDate.parse(s).also{check(it.toString()==s)}
    private fun rows(m:Map<*,*>,key:String):List<Map<*,*>> {
        val list=m[key] as? List<*> ?: error("ATOMIC_ARRAY_REQUIRED")
        check(list.size<=10000);return list.map(::obj)
    }
    private fun <T> frozen(l:List<T>)=Collections.unmodifiableList(l.toList())
    fun decode(raw:String,q:Request):Evidence {
        require(uuid.matches(q.circle)&&(q.student==null||uuid.matches(q.student)))
        require(q.track in setOf("all","general_hifz","tathbit")&&(q.kind=="all"||q.kind in kinds))
        require(q.family in setOf("session","individual","behavior","points","program","guardian","guardian_staff"))
        require(q.family!="guardian"||(q.student!=null&&q.track=="all"&&q.kind=="all"))
        val from=date(q.from);val to=date(q.to)
        require(ChronoUnit.DAYS.between(from,to) in 0L..366L)
        require(raw.length<=8_000_000)
        val m=obj(MinimalJsonParser(raw).parse())
        check(m["official"]==false){"ATOMIC_OFFICIAL_FORBIDDEN"}
        val status=text(m,"status")
        if(status!="diagnostic"){
            exact(m,setOf("status","official"))
            check(status in setOf("denied","invalid_request","limit_exceeded","identity_unavailable"))
            error("ATOMIC_SOURCE_UNAVAILABLE:"+status)
        }
        exact(m,setOf("status","official","readMethod","scopeId","from","to","track","sessionType","studentId",
            "trackBasis","historicalRoster","sessions","attendance","recitations","family","behavior"))
        check(m["readMethod"]=="single_statement"&&m["scopeId"]==q.circle&&m["from"]==q.from&&m["to"]==q.to&&
            m["track"]==q.track&&m["sessionType"]==q.kind&&m["studentId"]==q.student&&
            m["trackBasis"]=="current_visible_track"&&m["historicalRoster"]=="unknown"&&m["family"]==q.family)
        val sessions=rows(m,"sessions").map{row->
            exact(row,setOf("sessionId","date","kind","status"))
            val day=text(row,"date");check(date(day) in from..to)
            val kind=text(row,"kind");check(q.kind=="all"||q.kind==kind)
            val state=text(row,"status");check(state!="cancelled")
            Session(id(row,"sessionId"),day,kind,state=="closed")
        }
        val byId=sessions.associateBy{it.id};check(byId.size==sessions.size)
        val names=mutableMapOf<String,Pair<String,String?>>()
        fun identity(row:Map<*,*>):Pair<String,String>{
            val student=id(row,"studentId");check(q.student==null||q.student==student)
            val name=text(row,"name",4000)
            val track=row["track"]?.let{ text(row,"track") }
            check(q.track=="all"||q.track==track||q.track=="general_hifz"&&track=="sard")
            val identity=name to track
            check(names.put(student,identity)?.let{it==identity}!=false)
            return student to name
        }
        val attendance=rows(m,"attendance").map{row->
            exact(row,setOf("recordId","sessionId","studentId","name","track","status"))
            val (student,name)=identity(row);val state=text(row,"status")
            check(state in setOf("present","late","absent","excused"))
            Attendance(id(row,"recordId"),byId.getValue(id(row,"sessionId")),student,name,state)
        }
        val recitations=rows(m,"recitations").map{row->
            exact(row,setOf("recordId","sessionId","studentId","name","track","activity","evaluation","scoringVersion")+numericFields)
            val (student,name)=identity(row)
            val fields=numericFields.associateWith{key->row[key]?.let{value->
                (value as? String)?.also{check(number.matches(it))}?:error("ATOMIC_INVALID_NUMBER")
            }}
            Recitation(id(row,"recordId"),byId.getValue(id(row,"sessionId")),student,name,text(row,"activity"),
                Collections.unmodifiableMap(fields),row["evaluation"]?.let{text(row,"evaluation")},row["scoringVersion"]?.let{text(row,"scoringVersion")})
        }
        val behavior=rows(m,"behavior").map{row->
            exact(row,setOf("recordId","sessionId","studentId","name","track","behavior","score"))
            val (student,name)=identity(row)
            val score=row["score"]?.let{(it as? String)?.also{v->check(number.matches(v))}?:error("INVALID_BEHAVIOR_SCORE")}
            Behavior(id(row,"recordId"),byId.getValue(id(row,"sessionId")),student,name,row["behavior"]?.let{text(row,"behavior")},score)
        }
        check(q.family in setOf("individual","behavior","guardian_staff")||behavior.isEmpty())
        check(q.family!="behavior"||(attendance.isEmpty()&&recitations.isEmpty()))
        check(q.family!="points"||attendance.isEmpty())
        check(recitations.all{q.family in setOf("session","individual","points","program")||it.fields["points"]==null})
        check(recitations.all{q.family=="program"||it.fields["programScore"]==null})
        check(behavior.map{it.id}.distinct().size==behavior.size)
        check(attendance.size+recitations.size+behavior.size<=10000)
        check(attendance.map{it.id}.distinct().size==attendance.size&&recitations.map{it.id}.distinct().size==recitations.size)
        return Evidence(frozen(attendance),frozen(recitations),frozen(sessions),
            ReportCanonicalHasherV2.sha256Hex("atomic-visible-v2:"+ReportCanonicalHasherV2.canonicalizeJcs(m)),frozen(behavior))
    }
}

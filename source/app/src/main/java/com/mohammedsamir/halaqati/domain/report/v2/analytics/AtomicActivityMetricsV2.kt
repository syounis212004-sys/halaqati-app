package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2
import java.math.BigDecimal
import java.util.Collections

/** Visible closed-session workload, not plan achievement. Quality requires explicit evaluation
 * and comparable activity/scoring version; absent input remains unknown, never zero. */
internal data class AtomicActivityMetricV2(
    val activity:String,val scoringVersion:String?,val observedCount:Int,val pageSampleCount:Int,
    val workload:MetricValueV2?,val quality:MetricValueV2?,
)

internal object AtomicActivityMetricsV2 {
    private val rated=setOf("excellent","very_good","good","repeat")
    private val comparable=setOf("new_hifz","review_near","review_far","sard","tathbit")
    fun compute(evidence:AtomicSessionSourceV2.Evidence):List<AtomicActivityMetricV2>{
        val closed=evidence.recitations.filter{it.session.closed}
        require(closed.map{it.id}.distinct().size==closed.size)
        val groups=closed.groupBy{it.activity to it.scoringVersion}.entries
            .sortedWith(compareBy({it.key.first},{it.key.second.orEmpty()}))
        return Collections.unmodifiableList(groups.map{(key,rows)->
            val pages=rows.map{r->r.fields["pages"]?.also{
                require(BigDecimal(it).signum()>=0)
            }}
            val observedPages=pages.filterNotNull()
            val workload=if(observedPages.isEmpty())null else ReportAnalyticsV2.sumWorkloadPages(observedPages)
            val quality=if(key.first !in comparable||key.second.isNullOrBlank())null else
                ReportAnalyticsV2.computeWeightedQuality(rows.mapIndexed{i,r->
                    val score=r.fields["quality"]?.takeIf{r.evaluation in rated&&pages[i]!=null}
                    QualityObservationV2(pages[i]?:"0",score)
                })
            AtomicActivityMetricV2(key.first,key.second,rows.size,observedPages.size,workload,quality)
        })
    }
}

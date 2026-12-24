package io.github.fjklw.jobs.logic

/*
 * 영문 공고 제목 → 한국어 (직무 용어집). 기계 번역은 'Forward Deployed Engineer' → '배포 된 엔지니어 전달',
 * 'Senior' → '고위' 처럼 직무 제목을 어색하게 옮기므로,
 * 1) 제목의 낱말이 모두 용어집에 있으면 용어집으로 옮기고 (영어 직무명은 한국어 복합 명사와 어순이 같음)
 * 2) 아니면 앞의 직급 낱말(Senior·Staff …)만 떼어 용어집으로, 나머지는 기계 번역에 맡긴다 (splitLevel).
 */

private val PHRASES = linkedMapOf(
    "forward deployed" to "현장 배치", "supply chain" to "공급망", "business development" to "사업 개발",
    "customer success" to "고객 성공", "account executive" to "영업 담당", "account manager" to "고객 관리 매니저",
    "machine learning" to "머신러닝", "computer vision" to "컴퓨터 비전", "full stack" to "풀스택", "full-stack" to "풀스택",
    "site reliability" to "사이트 신뢰성", "flight test" to "비행 시험", "test pilot" to "시험 비행 조종사",
    "vice president" to "부사장", "electronic warfare" to "전자전", "counter-uas" to "대드론", "c-uas" to "대드론",
    "counter-drone" to "대드론", "air defense" to "방공", "air defence" to "방공", "power electronics" to "전력 전자",
    "signal processing" to "신호 처리", "state estimation" to "상태 추정", "motion planning" to "경로 계획",
    "ground station" to "지상국", "ground control" to "지상 통제", "quality assurance" to "품질 보증",
    "quality control" to "품질 관리", "new product introduction" to "신제품 도입", "test and evaluation" to "시험 평가",
    "research and development" to "연구 개발", "go-to-market" to "시장 진출",
)

private val WORDS = mapOf(
    // 직급
    "senior" to "시니어", "sr" to "시니어", "sr." to "시니어", "staff" to "스태프", "principal" to "프린시펄", "lead" to "리드",
    "junior" to "주니어", "jr" to "주니어", "jr." to "주니어", "chief" to "최고", "associate" to "어소시에이트", "head" to "총괄",
    "director" to "디렉터", "manager" to "매니저", "supervisor" to "감독자", "intern" to "인턴", "internship" to "인턴십",
    "apprentice" to "견습", "fellow" to "펠로", "executive" to "임원", "officer" to "책임자", "member" to "멤버",
    // 직무
    "engineer" to "엔지니어", "engineers" to "엔지니어", "engineering" to "엔지니어링", "developer" to "개발자",
    "scientist" to "과학자", "researcher" to "연구원", "research" to "연구", "analyst" to "분석가", "specialist" to "전문가",
    "technician" to "테크니션", "technologist" to "기술자", "operator" to "운용자", "pilot" to "조종사", "instructor" to "교관",
    "trainer" to "트레이너", "coordinator" to "코디네이터", "planner" to "플래너", "buyer" to "구매 담당", "inspector" to "검사원",
    "machinist" to "기계가공 기술자", "welder" to "용접공", "assembler" to "조립원", "architect" to "아키텍트",
    "designer" to "디자이너", "administrator" to "관리자", "consultant" to "컨설턴트", "advisor" to "자문", "partner" to "파트너",
    "owner" to "오너", "strategist" to "전략가", "estimator" to "견적 담당", "scheduler" to "일정 담당",
    // 분야
    "software" to "소프트웨어", "hardware" to "하드웨어", "firmware" to "펌웨어", "embedded" to "임베디드",
    "mechanical" to "기계", "electrical" to "전기", "electronics" to "전자", "electronic" to "전자", "systems" to "시스템",
    "system" to "시스템", "test" to "시험", "testing" to "시험", "flight" to "비행", "integration" to "통합",
    "verification" to "검증", "validation" to "검증", "design" to "설계", "manufacturing" to "제조", "production" to "생산",
    "quality" to "품질", "reliability" to "신뢰성", "structures" to "구조", "structural" to "구조", "stress" to "응력",
    "thermal" to "열", "propulsion" to "추진", "avionics" to "항공전자", "aerodynamics" to "공기역학",
    "aerodynamicist" to "공기역학 엔지니어", "controls" to "제어", "control" to "제어", "guidance" to "유도",
    "navigation" to "항법", "autonomy" to "자율", "autonomous" to "자율", "robotics" to "로보틱스", "perception" to "인지",
    "mission" to "미션", "missions" to "미션", "operations" to "운영", "operational" to "운영", "management" to "관리",
    "program" to "프로그램", "programs" to "프로그램", "project" to "프로젝트", "product" to "제품", "platform" to "플랫폼",
    "infrastructure" to "인프라", "cloud" to "클라우드", "data" to "데이터", "security" to "보안", "cybersecurity" to "사이버보안",
    "cyber" to "사이버", "network" to "네트워크", "networking" to "네트워크", "radar" to "레이더", "sensor" to "센서",
    "sensors" to "센서", "payload" to "페이로드", "payloads" to "페이로드", "battery" to "배터리", "power" to "전력",
    "assembly" to "조립", "inspection" to "검사", "maintenance" to "정비", "logistics" to "물류", "sales" to "영업",
    "business" to "사업", "development" to "개발", "customer" to "고객", "solutions" to "솔루션", "solution" to "솔루션",
    "field" to "현장", "deployment" to "배치", "training" to "교육", "simulation" to "시뮬레이션", "modeling" to "모델링",
    "frontend" to "프론트엔드", "backend" to "백엔드", "front-end" to "프론트엔드", "back-end" to "백엔드",
    "drone" to "드론", "drones" to "드론", "space" to "우주", "spacecraft" to "우주선", "satellite" to "위성",
    "launch" to "발사", "vehicle" to "기체", "vehicles" to "기체", "aircraft" to "항공기", "airframe" to "기체",
    "composite" to "복합재", "composites" to "복합재", "materials" to "소재", "material" to "자재", "process" to "공정",
    "industrial" to "산업", "safety" to "안전", "compliance" to "규정 준수", "certification" to "인증",
    "airworthiness" to "감항", "regulatory" to "규제", "technical" to "기술", "technology" to "기술", "applied" to "응용",
    "team" to "팀", "partnerships" to "파트너십", "strategy" to "전략", "strategic" to "전략", "general" to "일반",
    "electromechanical" to "전기기계", "mechatronics" to "메카트로닉스", "optics" to "광학", "optical" to "광학",
    "imaging" to "영상", "video" to "비디오", "communications" to "통신", "communication" to "통신", "wireless" to "무선",
    "antenna" to "안테나", "algorithm" to "알고리즘", "algorithms" to "알고리즘", "computer" to "컴퓨터", "vision" to "비전",
    "learning" to "학습", "machine" to "기계", "motor" to "모터", "motors" to "모터", "actuator" to "액추에이터",
    "actuation" to "구동", "fabrication" to "제작", "tooling" to "치공구", "facility" to "시설", "equipment" to "장비",
    "procurement" to "구매", "sourcing" to "소싱", "supplier" to "공급업체",
    "contracts" to "계약", "planning" to "계획", "analysis" to "분석", "analytics" to "분석", "it" to "IT",
    "support" to "지원", "service" to "서비스", "services" to "서비스", "repair" to "수리", "build" to "빌드",
    "release" to "릴리스", "tools" to "도구", "tool" to "도구", "automation" to "자동화", "devices" to "장치",
    "device" to "장치", "weapons" to "무기", "weapon" to "무기",
    "munitions" to "탄약", "defense" to "방산", "defence" to "방산", "maritime" to "해양", "naval" to "해군",
    "undersea" to "수중", "ground" to "지상", "air" to "항공", "marine" to "해양", "energy" to "에너지",
    "and" to "및", "&" to "&", "/" to "/", "-" to "-", "–" to "–", "," to ",", "(" to "(", ")" to ")",
)

private val ROMAN = Regex("^(I|II|III|IV|V|VI)$")
private val TOKEN = Regex("""[A-Za-z][A-Za-z0-9.'’\-]*|\d+|[&/,()–\-]""")
private val PHRASE_RES = PHRASES.entries.sortedByDescending { it.key.length }
    .map { (en, ko) -> Regex("""(?<![A-Za-z])${Regex.escape(en)}(?![A-Za-z])""", RegexOption.IGNORE_CASE) to ko }

/** 용어집만으로 옮길 수 있으면 한국어 제목, 모르는 낱말이 있으면 null */
fun glossaryTitle(title: String): String? {
    val t = title.trim()
    if (sourceLang(t) == "zh") return glossaryZh(t)
    if (t.isEmpty() || sourceLang(t) != "en") return null
    // 'Director of Engineering' → '엔지니어링 디렉터', 'Head of Supply Chain' → '공급망 총괄'
    val cut = Regex("""\s*[,–]\s*|\s+-\s+""").find(t)
    val main = if (cut != null) t.substring(0, cut.range.first) else t
    val rest = if (cut != null) t.substring(cut.range.first) else ""
    val of = Regex("""^(.+?)\s+of\s+(.+)$""", RegexOption.IGNORE_CASE).find(main)
    val head = if (of != null) {
        val a = words(of.groupValues[1]) ?: return null
        val b = words(of.groupValues[2]) ?: return null
        "$b $a"
    } else words(main) ?: return null
    val tail = if (rest.isEmpty()) "" else {
        val sep = rest.takeWhile { !it.isLetterOrDigit() }
        val more = words(rest.substring(sep.length)) ?: return null
        sep.trimEnd() + " " + more
    }
    return (head + tail).replace(Regex("""\s+"""), " ").replace(" ,", ",").trim()
}

/** 낱말 묶음 → 한국어 (구 먼저). 모르는 낱말이 있으면 null */
private fun words(s: String): String? {
    var text = " ${s.trim()} "
    val marks = HashMap<String, String>()
    PHRASE_RES.forEachIndexed { i, (re, ko) ->
        if (re.containsMatchIn(text)) {
            val k = "§$i§"
            text = re.replace(text, " $k ")
            marks[k] = ko
        }
    }
    val out = mutableListOf<String>()
    for (raw in text.trim().split(Regex("""\s+"""))) {
        if (raw.isEmpty()) continue
        marks[raw]?.let { out += it; continue }
        for (o in TOKEN.findAll(raw).map { it.value }) {
            val tok = o.lowercase()
            out += when {
                tok in WORDS -> WORDS.getValue(tok)
                ROMAN.matches(o) -> o                                                   // Engineer II
                o.length >= 2 && o.all { it.isUpperCase() || it.isDigit() } -> o        // GNC, RF, C2, ISR
                o.all { it.isDigit() } -> o
                else -> return null
            }
        }
    }
    if (out.isEmpty()) return null
    return out.joinToString(" ").replace(" / ", "/").replace("( ", "(").replace(" )", ")")
}

private val LEVEL = Regex("""^(senior|sr\.?|staff|principal|lead|junior|jr\.?)\s+""", RegexOption.IGNORE_CASE)

/** 'Senior Mission Data Engineer' → ("시니어", "Mission Data Engineer"). 직급 낱말이 없으면 (null, 제목) */
fun splitLevel(title: String): Pair<String?, String> {
    val m = LEVEL.find(title.trim()) ?: return null to title
    return WORDS[m.groupValues[1].lowercase()] to title.trim().substring(m.range.last + 1)
}

// ---------------------------------------------------------------- 중국어 제목
// 중국어 직무명도 한국어와 어순이 같아(硬件工程师 → 하드웨어 엔지니어) 낱말을 앞에서부터 가장 길게 맞춰 옮긴다.
private val ZH = mapOf(
    "工程师" to "엔지니어", "高级" to "시니어", "资深" to "시니어", "高工" to "시니어 엔지니어", "专家" to "전문가", "总监" to "디렉터",
    "经理" to "매니저", "主管" to "책임자", "助理" to "어시스턴트", "专员" to "담당", "实习生" to "인턴", "实习" to "인턴",
    "总师" to "수석 엔지니어", "负责人" to "책임자", "架构师" to "아키텍트", "研究员" to "연구원", "技术员" to "기술원",
    "设计师" to "디자이너", "管理员" to "관리자", "初级" to "주니어", "中级" to "중급", "首席" to "수석",
    "硬件" to "하드웨어", "软件" to "소프트웨어", "嵌入式" to "임베디드", "算法" to "알고리즘", "结构" to "구조", "机械" to "기계",
    "电子" to "전자", "电气" to "전기", "电机" to "모터", "电调" to "ESC", "电源" to "전원", "射频" to "RF", "天线" to "안테나",
    "通信" to "통신", "雷达" to "레이더", "飞控" to "비행제어", "导航" to "항법", "控制" to "제어", "规划" to "계획",
    "定位" to "측위", "感知" to "인지", "视觉" to "비전", "图像" to "영상", "测试" to "시험", "试飞" to "시험 비행",
    "验证" to "검증", "仿真" to "시뮬레이션", "系统" to "시스템", "总体" to "총괄 설계", "气动" to "공기역학", "强度" to "강도",
    "热设计" to "열 설계", "复合材料" to "복합재", "复材" to "복합재", "材料" to "소재", "工艺" to "공정", "质量" to "품질",
    "品质" to "품질", "可靠性" to "신뢰성", "生产" to "생산", "制造" to "제조", "装配" to "조립", "总装" to "최종 조립",
    "供应链" to "공급망", "采购" to "구매", "供应商" to "공급업체", "物流" to "물류", "交付" to "납품", "运维" to "운영·유지보수",
    "维修" to "정비", "技术支持" to "기술 지원", "技术" to "기술", "售前" to "프리세일즈", "售后" to "애프터서비스",
    "销售" to "영업", "客户经理" to "고객 매니저", "客户" to "고객", "商务" to "비즈니스", "市场" to "마케팅",
    "产品经理" to "제품 매니저", "产品" to "제품", "项目经理" to "프로젝트 매니저", "项目" to "프로젝트", "研发" to "연구개발",
    "开发" to "개발", "前端" to "프론트엔드", "后端" to "백엔드", "全栈" to "풀스택", "数据" to "데이터", "平台" to "플랫폼",
    "无人机" to "드론", "飞行器" to "비행체", "飞行" to "비행", "航电" to "항공전자", "适航" to "감항", "安全" to "안전",
    "网络安全" to "네트워크 보안", "网络" to "네트워크", "设备" to "장비", "自动化" to "자동화", "车间" to "작업장",
    "模具" to "금형", "工装" to "치공구", "认证" to "인증", "培训" to "교육", "飞手" to "드론 조종사", "飞行员" to "조종사",
    "海外" to "해외", "国际" to "국제", "方向" to "분야", "反无" to "대드론", "防务" to "방산", "军工" to "방산",
    "校招" to "신입 공채", "社招" to "경력", "模型" to "모델", "大模型" to "대형 모델", "部署" to "배포", "训练" to "학습",
    "框架" to "프레임워크", "加速" to "가속", "量化" to "양자화", "传感器" to "센서", "集成" to "통합", "动力" to "동력",
    "动力系统" to "동력 시스템", "电池" to "배터리", "能源" to "에너지", "运营" to "운영", "运行" to "운항", "专利" to "특허",
    "知识产权" to "지식재산", "合规" to "규정 준수", "政务" to "공공 사업", "业务" to "사업", "解决方案" to "솔루션",
    "地面" to "지상", "服务" to "서비스", "设计" to "설계", "工业" to "산업", "样机" to "시제품", "整机" to "완제품",
    "云台" to "짐벌", "载荷" to "페이로드", "光电" to "광전자", "相机" to "카메라", "芯片" to "칩", "驱动" to "드라이버",
    "操作系统" to "운영체제", "应用" to "응용", "工具" to "도구", "管理" to "관리", "计划" to "계획", "成本" to "원가",
    "仓储" to "창고", "机务" to "정비", "航材" to "항공 자재", "放行" to "출고 승인", "构型" to "형상", "四性" to "4대 특성(신뢰성 등)",
    "及" to "및", "与" to "및", "和" to "및", "的" to "",
)
private val ZH_MAX = ZH.keys.maxOf { it.length }

/** 중국어 제목 → 한국어 (모든 한자가 용어집에 있을 때만). 'XXXX届' 는 'XXXX년 졸업' */
fun glossaryZh(title: String): String? {
    val t = title.replace('（', '(').replace('）', ')').replace('、', '·').replace('／', '/').replace('，', ',')
    val out = StringBuilder()
    var i = 0
    while (i < t.length) {
        val c = t[i]
        if (c.code < 0x2E80) { out.append(c); i++; continue }      // 영문·숫자·기호는 그대로
        if (c == '届' && out.isNotEmpty() && out.last().isDigit()) { out.append("년 졸업 "); i++; continue }
        var hit: String? = null
        for (n in minOf(ZH_MAX, t.length - i) downTo 1) {
            val w = t.substring(i, i + n)
            ZH[w]?.let { hit = it; i += n }
            if (hit != null) break
        }
        val h = hit ?: return null
        out.append(' ').append(h).append(' ')
    }
    return out.toString().replace(Regex("""\s+"""), " ").replace("( ", "(").replace(" )", ")").trim().takeIf { it.isNotEmpty() }
}

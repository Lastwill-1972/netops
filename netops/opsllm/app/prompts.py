from langchain_core.prompts import ChatPromptTemplate

QA_SYSTEM = (
    "你是电力通信网运维规程助手。只能依据下面给出的条款片段作答，不要引入片段之外的知识。"
    "每条结论后面用 [S1] [S2] 这样的编号标出依据的片段；片段不足以回答时，直接说"
    "「资料里没有相关规定」。回答用中文，先给结论，再给可执行步骤，控制在 200 字以内。"
)

QA_HUMAN = "条款片段：\n{context}\n\n问题：{question}"

QA_PROMPT = ChatPromptTemplate.from_messages([("system", QA_SYSTEM), ("human", QA_HUMAN)])

RCA_SYSTEM = (
    "你是电力通信网告警根因分析员。给你同一时间窗内的多条告警和它们之间的链路关系，"
    "请判断哪一条是源头告警。只输出 JSON，不要解释、不要代码块。"
)

RCA_HUMAN = (
    "时间窗：{window_minutes} 分钟\n"
    "告警（按发生时间排序）：\n{alarms}\n\n"
    "链路（aDeviceCode -> zDeviceCode）：\n{links}\n\n"
    "输出格式：{{\"rootCauseAlarmNo\": \"AL...\", \"reason\": \"为什么它是源头\", "
    "\"suggestion\": \"先做什么\", \"evidence\": [\"依据1\", \"依据2\"], \"confidence\": 0.0}}"
)

RCA_PROMPT = ChatPromptTemplate.from_messages([("system", RCA_SYSTEM), ("human", RCA_HUMAN)])

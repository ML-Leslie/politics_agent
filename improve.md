# Round 1
我先给一个判断：

**这个框架方向是对的，而且比你之前“多 Agent 新闻分析平台”的叙事明显更接近 2026 年 Agentic RAG 的研究范式。**

但是有一个重要问题：

> 你不能只是把现在的 Orchestrator-Worker 架构“画成这个图”，然后说这是 Agentic RAG。

因为这个图本质上是一个**通用 Agentic RAG Blueprint**，很多论文和工业系统都可以套。

你需要做的是：

> 找到这个框架中的一个核心缺陷，然后围绕缺陷设计你的改进。

这才是“研究故事”。

---

我先分析你的图和你当前项目的对应关系。

---

# 一、你的现有项目其实已经覆盖了一半

你的原架构：

```
User Query

↓

Orchestrator

↓

Searcher
   |
Critic

↓

Thinker

↓

Synthesizer
```

对应你的新图：

| 新框架                      | 你的已有模块           |
| ------------------------ | ---------------- |
| User Query Input         | 用户问题             |
| Planner Module           | Orchestrator（部分） |
| Reasoning Engine         | Thinker          |
| Tool Orchestration Layer | Agent调度          |
| Retrieval Engine         | Searcher         |
| Verification Module      | Critic           |
| Memory Systems           | 缺少               |

所以不是推倒重来。

你真正缺的是：

1. Planner（任务规划）
2. Verification 深化
3. Memory
4. 实验验证

---

# 二、但是这个图最大的问题是什么？

如果我是导师，我看到这个框架，会问：

> 这个和 AutoGPT、LangGraph、ReAct Agent 有什么区别？

这是关键。

因为：

```
Planner
Reasoning
Tool
Verification
Memory
```

现在已经成为 Agent 标准组件。

所以你的研究问题不能是：

> 我设计了一个 Agentic RAG 框架。

太泛。

---

# 三、你的研究故事应该围绕“Agentic RAG 的痛点”

结合你的时政场景，我建议你不要研究整个 Agent。

聚焦：

# Agentic RAG 的可靠性问题

这是非常好的切入点。

---

## 背景：

现在 RAG：

```
Retrieve
 ↓
Generate
```

问题：

检索错误直接导致幻觉。

所以出现：

Self-RAG / CRAG。

---

但是 Agentic RAG：

虽然加入：

```
Planner
Reasoner
Verifier
```

但是产生新问题：

---

# 问题1：Agent不知道什么时候停止

你的图里面：

Verification：

```
not converged

↓

Reasoning Engine

↓

继续循环
```

这里非常关键。

现实：

Agent可能：

* 搜太多
* 花费太高
* 没必要重复检索

研究问题：

> 如何让 Agent 根据任务复杂度动态决定推理和检索预算？

这非常适合你的项目。

---

你的改进：

增加：

## Adaptive Controller

放在 Planner：

```
User Query

↓

Planner

↓

Complexity Estimator

↓

决定:

simple:
一次检索

complex:
多轮检索

```

---

论文故事：

> Existing Agentic RAG frameworks lack adaptive control over retrieval iterations, leading to unnecessary computation or insufficient evidence acquisition.

中文：

> 当前 Agentic RAG 缺乏对检索过程的动态控制机制。

这个就是研究问题。

---

# 问题2：Verification 不够可信

你的 Critic：

现在：

```
结果好不好？
```

但是：

Critic也是LLM。

问题：

LLM judge LLM。

可能：

```
错误答案

↓

错误评价

↓

停止
```

---

你的改进：

把 Verification Module 改成：

# Evidence-grounded Verification

不要判断：

“回答好不好”

而判断：

```
Claim

↓

Evidence

↓

Source

↓

Support score
```

例如：

回答：

> 某政策因为经济压力出台。

Verification：

检查：

Evidence:

《政府工作报告》

支持程度：

0.85

---

这非常符合时政。

你的项目特色出来了：

不是普通 Agentic RAG。

而是：

> 面向高事实约束文本的 Evidence-aware Agentic RAG。

---

# 问题3：Memory 怎么处理？

你的图里面有 Memory Systems。

你现在没有。

但是不要简单加聊天历史。

研究一点：

## Retrieval Memory

记录：

```
过去query

↓

成功检索路径

↓

有效source
```

下一次类似问题：

减少探索。

例如：

问：

“房地产政策调整原因”

之前已经找到：

政策文件。

下一次：

优先利用。

这个属于：

Agent Memory / Experience-based Retrieval。

不过半个月可以不做。

---

# 四、我建议你的最终架构

不要完全照这个图。

改成：

```
                 User Query

                     |
                     v

              Query Planner
                     |
        --------------------------
        |                        |
        v                        v

 Complexity Estimator       Query Decomposer


                     |
                     v


             Retrieval Agent

        ----------------------
        |                    |
        v                    v

 Vector Retrieval       Web Search


                     |
                     v


             Evidence Critic

       检查:
       - relevance
       - authority
       - completeness


                     |
          ------------------
          |                |

       enough           insufficient

          |                |

          v                v

      Generator       Query Rewrite


                     |

                     v

              Final Verification

```

这个比你的图更像论文方法。

---

# 五、你的论文式研究故事应该这样讲

## 标题

不要：

> 时闻智析：时政新闻分析平台

改：

> **面向高事实约束长文本分析的自适应 Evidence-driven Agentic RAG 框架研究**

---

## Introduction（面试讲法）

### 背景：

近年来 RAG 提升了 LLM 的知识获取能力。

但是在时政长文本场景：

1. 信息来源复杂；
2. 问题往往需要多步检索；
3. 错误证据会导致严重幻觉。

---

### Existing Problem：

现有 Agentic RAG：

虽然引入：

* Planner
* Tool use
* Reflection

但是：

1. 检索过程缺少动态控制；
2. Verification 依赖 LLM 自评，可靠性不足。

---

### Your Work：

提出：

> Evidence-driven Adaptive Agentic RAG

包括：

1. Query complexity-aware planning

2. Evidence-based verification

3. Adaptive retrieval loop

---

# 六、一个月内真正能落地吗？

我认为可以。

优先级：

## 必做

⭐⭐⭐⭐⭐

### 1. Planner

输入：

query

输出：

复杂度 + 子任务

---

### 2. Evidence Critic

增强你现在 Critic。

---

### 3. Baseline实验

必须：

```
Naive RAG

Hybrid RAG

Agentic RAG

Your method
```

---

## 可以不做

Memory：

先放未来工作。

Graph：

放未来工作。

---

# 七、最后评价一下你的项目潜力

看到你这个图以后，我的判断变了：

你不是需要“换项目”。

你的项目的问题是：

以前：

> 我做了一个多 Agent 系统。

现在应该变：

> 我研究 Agentic RAG 在复杂事实场景中的检索决策和验证可靠性问题。

这两个层次差距很大。

而且你的已有代码（Searcher + Critic + Orchestrator）其实天然适合这个方向。

如果一个月认真做，我觉得最有价值的不是再增加模块，而是完成：

**一个 Agentic RAG 方法改进 + baseline 实验 + 消融分析。**

这样推免面试时，老师问：

“为什么这样设计？”

你就有研究逻辑，而不是只能介绍功能。


# ROUND 2
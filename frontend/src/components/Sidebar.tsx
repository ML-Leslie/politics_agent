import type { Conversation } from '../types'

interface SidebarProps {
  conversations: Conversation[]
  activeCid: string | null
  onSelect: (cid: string) => void
  onNewChat: () => void
}

/** 格式化时间显示 */
function formatTime(iso: string): string {
  const d = new Date(iso)
  const now = new Date()
  const isToday = d.toDateString() === now.toDateString()
  if (isToday) {
    return d.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
  }
  return d.toLocaleDateString('zh-CN', { month: 'short', day: 'numeric' })
}

export default function Sidebar({ conversations, activeCid, onSelect, onNewChat }: SidebarProps) {
  return (
    <aside className="sidebar">
      <div className="sidebar-header">
        <h1>时政分析</h1>
        <p className="subtitle">Political Analysis Platform</p>
        <button className="new-chat-btn" onClick={onNewChat}>
          新对话
        </button>
      </div>
      <div className="conversation-list">
        {conversations.length === 0 ? (
          <div className="conversation-empty">
            暂无对话记录
            <br />
            点击「新对话」开始
          </div>
        ) : (
          conversations.map(c => (
            <button
              key={c.conversationId}
              className={`conversation-item${c.conversationId === activeCid ? ' active' : ''}`}
              onClick={() => onSelect(c.conversationId)}
            >
              <div className="conv-title">{c.title || '新对话'}</div>
              <div className="conv-meta">
                <span>{c.messageCount} 条消息</span>
                <span>{formatTime(c.updatedAt)}</span>
              </div>
            </button>
          ))
        )}
      </div>
    </aside>
  )
}

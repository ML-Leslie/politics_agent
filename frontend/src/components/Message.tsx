import type { Message as MessageType } from '../types'

interface MessageProps {
  message: MessageType
  isStreaming: boolean
}

/** 格式化时间戳 */
function formatTime(iso: string): string {
  const d = new Date(iso)
  return d.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
}

/** 渲染 AI 消息内容，处理 Markdown 式的粗体和换行 */
function renderContent(text: string): string {
  // 简单处理：保留换行
  return text
}

export default function Message({ message, isStreaming }: MessageProps) {
  const isError = message.content.startsWith('【错误】')
  const className = [
    'message',
    message.role,
    isStreaming ? 'streaming' : '',
    isError ? 'error' : '',
  ].filter(Boolean).join(' ')

  return (
    <div className={className}>
      <div className="message-time">
        {message.role === 'user' ? '你' : 'AI'}
        {' · '}
        {formatTime(message.createdAt)}
      </div>
      <div className="message-body">
        {renderContent(message.content)}
      </div>
    </div>
  )
}

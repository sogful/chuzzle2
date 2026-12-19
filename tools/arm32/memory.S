.section .rodata
success: .ascii "x86-64 guest passed high address, SSE2 and memory protection checks\n"
.set length, . - success
.text
.global _start
_start:
    movabs $0x140000000, %rdi
    mov $0x59b000, %esi
    mov $3, %edx
    mov $0x22, %r10d
    mov $-1, %r8
    xor %r9d, %r9d
    mov $9, %eax
    syscall
    cmp %rdi, %rax
    jne mapping
    mov %rax, %r12
    movabs $0x13579bdf2468ace0, %rbx
    movq %rbx, %xmm0
    paddq %xmm0, %xmm0
    movdqu %xmm0, 0xff8(%r12)
    movq %rbx, 0x59aff8(%r12)
    mov $1, %edx
    mov $10, %eax
    syscall
    test %rax, %rax
    jne protection
    cmp %rbx, 0x59aff8(%r12)
    jne mismatch
    add %rbx, %rbx
    cmp %rbx, 0xff8(%r12)
    jne mismatch
    mov $11, %eax
    syscall
    test %rax, %rax
    jne release
    xor %edi, %edi
    mov $12, %eax
    syscall
    mov %rax, %r12
    lea 0x2000(%rax), %rdi
    and $-4096, %rdi
    mov $4096, %esi
    mov $3, %edx
    mov $0x32, %r10d
    mov $-1, %r8
    xor %r9d, %r9d
    mov $9, %eax
    syscall
    cmp %rdi, %rax
    jne overlap
    mov %rax, %r13
    movl $42, (%r13)
    lea 0x1000(%r13), %rdi
    mov $12, %eax
    syscall
    cmp %r12, %rax
    jne overlap
    cmpl $42, (%r13)
    jne overlap
    xor %edi, %edi
    mov $0x9000000, %esi
    mov $0x22, %r10d
    mov $9, %eax
    syscall
    test %rax, %rax
    js overlap
    shr $32, %rax
    test %rax, %rax
    jz overlap
    mov $1, %eax
    mov $1, %edi
    lea success(%rip), %rsi
    mov $length, %edx
    syscall
    xor %edi, %edi
    jmp finish
mapping:
    mov $11, %edi
    jmp finish
protection:
    mov $12, %edi
    jmp finish
mismatch:
    mov $13, %edi
    jmp finish
release:
    mov $14, %edi
    jmp finish
overlap:
    mov $15, %edi
finish:
    mov $60, %eax
    syscall
